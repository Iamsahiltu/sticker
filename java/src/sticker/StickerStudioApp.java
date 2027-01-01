package sticker;

import sticker.StudioTheme.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.*;
import java.awt.event.*;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class StickerStudioApp extends JFrame {
    static class TextSpec {
        String text, fontFamily;
        Color textColor, gradEndColor, outlineColor;
        boolean gradient, bold, italic;
        int fontSize, outlinePx;

        TextSpec copy() {
            TextSpec t = new TextSpec();
            t.text = text; t.fontFamily = fontFamily;
            t.textColor = textColor; t.gradEndColor = gradEndColor; t.outlineColor = outlineColor;
            t.gradient = gradient; t.bold = bold; t.italic = italic;
            t.fontSize = fontSize; t.outlinePx = outlinePx;
            return t;
        }
    }

    static class ShapeSpec {
        String shapeKind;
        int fillModeIdx, borderPx, zoomPct, wPct, hPct, cornerPct, sides, rotDeg;
        double panX, panY;
        Color fillColor, borderColor;
        BufferedImage sourceImg; // original photo before cropping, or null for solid shape
        // Optional text inside shape
        String text, textFont;
        Color textColor, textOutlineColor;
        int textSize, textOutlinePx, textOffsetYPct;

        ShapeSpec copy() {
            ShapeSpec s = new ShapeSpec();
            s.shapeKind = shapeKind; s.fillModeIdx = fillModeIdx;
            s.borderPx = borderPx; s.zoomPct = zoomPct; s.wPct = wPct; s.hPct = hPct;
            s.cornerPct = cornerPct; s.sides = sides; s.rotDeg = rotDeg;
            s.panX = panX; s.panY = panY;
            s.fillColor = fillColor; s.borderColor = borderColor;
            s.sourceImg = sourceImg;
            s.text = text; s.textFont = textFont;
            s.textColor = textColor; s.textOutlineColor = textOutlineColor;
            s.textSize = textSize; s.textOutlinePx = textOutlinePx; s.textOffsetYPct = textOffsetYPct;
            return s;
        }
    }

    static class QrSpec {
        String qrType, value, caption, logoPath, logoLabel;
        Color fgColor, bgColor;
        BufferedImage centerLogo;

        QrSpec copy() {
            QrSpec q = new QrSpec();
            q.qrType = qrType; q.value = value; q.caption = caption;
            q.logoPath = logoPath; q.logoLabel = logoLabel;
            q.fgColor = fgColor; q.bgColor = bgColor; q.centerLogo = centerLogo;
            return q;
        }
    }

    static class BarcodeSpec {
        String code, caption;
        int barHeight;

        BarcodeSpec copy() {
            BarcodeSpec b = new BarcodeSpec();
            b.code = code; b.caption = caption; b.barHeight = barHeight;
            return b;
        }
    }

    static class BadgeSpec {
        String topText, bottomText, fontFamily, logoName;
        Color textColor, badgeColor, borderColor;
        BufferedImage logoImg;
        int logoScalePct;

        BadgeSpec copy() {
            BadgeSpec b = new BadgeSpec();
            b.topText = topText; b.bottomText = bottomText; b.fontFamily = fontFamily;
            b.logoName = logoName; b.textColor = textColor; b.badgeColor = badgeColor;
            b.borderColor = borderColor; b.logoImg = logoImg; b.logoScalePct = logoScalePct;
            return b;
        }
    }

    static class BatchLabelSpec {
        String text, fontFamily;
        Color bgColor, fgColor;
        int fontSize;

        BatchLabelSpec copy() {
            BatchLabelSpec b = new BatchLabelSpec();
            b.text = text; b.fontFamily = fontFamily;
            b.bgColor = bgColor; b.fgColor = fgColor; b.fontSize = fontSize;
            return b;
        }
    }

    static class PhotoItem {
        String name;
        BufferedImage originalImg;
        BufferedImage img;
        int copies = 1;
        String sizeMode = "50 mm";
        Double targetWMm = 50.0;
        int rotationDeg = 0;
        boolean flipH = false;
        boolean flipV = false;
        TextSpec textSpec;
        ShapeSpec shapeSpec;
        QrSpec qrSpec;
        BarcodeSpec barcodeSpec;
        BadgeSpec badgeSpec;
        BatchLabelSpec batchLabelSpec;

        PhotoItem copy() {
            PhotoItem c = new PhotoItem();
            c.name = this.name;
            c.originalImg = this.originalImg;
            c.img = this.img;
            c.copies = this.copies;
            c.sizeMode = this.sizeMode;
            c.targetWMm = this.targetWMm;
            c.rotationDeg = this.rotationDeg;
            c.flipH = this.flipH;
            c.flipV = this.flipV;
            c.textSpec = this.textSpec != null ? this.textSpec.copy() : null;
            c.shapeSpec = this.shapeSpec != null ? this.shapeSpec.copy() : null;
            c.qrSpec = this.qrSpec != null ? this.qrSpec.copy() : null;
            c.barcodeSpec = this.barcodeSpec != null ? this.barcodeSpec.copy() : null;
            c.badgeSpec = this.badgeSpec != null ? this.badgeSpec.copy() : null;
            c.batchLabelSpec = this.batchLabelSpec != null ? this.batchLabelSpec.copy() : null;
            return c;
        }
    }

    static boolean isEditableItem(PhotoItem it) {
        return it != null && (it.textSpec != null || it.shapeSpec != null
                || it.qrSpec != null || it.barcodeSpec != null
                || it.badgeSpec != null || it.batchLabelSpec != null);
    }

    static String editLabelFor(PhotoItem it) {
        if (it == null) return "Edit Sticker…";
        if (it.textSpec != null) return "Edit Text Sticker…";
        if (it.shapeSpec != null) return "Edit Custom Shape…";
        if (it.qrSpec != null) return "Edit QR Sticker…";
        if (it.barcodeSpec != null) return "Edit Barcode…";
        if (it.badgeSpec != null) return "Edit Logo Badge…";
        if (it.batchLabelSpec != null) return "Edit Pill Label…";
        return "Edit Sticker…";
    }

    static Properties encodeItemSpecs(PhotoItem it) {
        if (!isEditableItem(it)) return null;
        Properties p = new Properties();
        if (it.textSpec != null) {
            TextSpec t = it.textSpec;
            p.setProperty("kind", "TEXT");
            p.setProperty("text", t.text != null ? t.text : "");
            p.setProperty("fontFamily", t.fontFamily != null ? t.fontFamily : "Segoe UI");
            p.setProperty("textColor", String.valueOf(t.textColor != null ? t.textColor.getRGB() : Color.WHITE.getRGB()));
            p.setProperty("gradEndColor", String.valueOf(t.gradEndColor != null ? t.gradEndColor.getRGB() : StudioTheme.ACCENT.getRGB()));
            p.setProperty("outlineColor", String.valueOf(t.outlineColor != null ? t.outlineColor.getRGB() : Color.BLACK.getRGB()));
            p.setProperty("gradient", String.valueOf(t.gradient));
            p.setProperty("bold", String.valueOf(t.bold));
            p.setProperty("italic", String.valueOf(t.italic));
            p.setProperty("fontSize", String.valueOf(t.fontSize));
            p.setProperty("outlinePx", String.valueOf(t.outlinePx));
        } else if (it.shapeSpec != null) {
            ShapeSpec s = it.shapeSpec;
            p.setProperty("kind", "SHAPE");
            p.setProperty("shapeKind", s.shapeKind != null ? s.shapeKind : "Circle");
            p.setProperty("fillModeIdx", String.valueOf(s.fillModeIdx));
            p.setProperty("borderPx", String.valueOf(s.borderPx));
            p.setProperty("zoomPct", String.valueOf(s.zoomPct));
            p.setProperty("wPct", String.valueOf(s.wPct));
            p.setProperty("hPct", String.valueOf(s.hPct));
            p.setProperty("cornerPct", String.valueOf(s.cornerPct));
            p.setProperty("sides", String.valueOf(s.sides));
            p.setProperty("rotDeg", String.valueOf(s.rotDeg));
            p.setProperty("panX", String.valueOf(s.panX));
            p.setProperty("panY", String.valueOf(s.panY));
            p.setProperty("fillColor", String.valueOf(s.fillColor != null ? s.fillColor.getRGB() : StudioTheme.ACCENT.getRGB()));
            p.setProperty("borderColor", String.valueOf(s.borderColor != null ? s.borderColor.getRGB() : Color.WHITE.getRGB()));
            p.setProperty("text", s.text != null ? s.text : "");
            p.setProperty("textFont", s.textFont != null ? s.textFont : "Segoe UI");
            p.setProperty("textColor", String.valueOf(s.textColor != null ? s.textColor.getRGB() : Color.WHITE.getRGB()));
            p.setProperty("textOutlineColor", String.valueOf(s.textOutlineColor != null ? s.textOutlineColor.getRGB() : Color.BLACK.getRGB()));
            p.setProperty("textSize", String.valueOf(s.textSize));
            p.setProperty("textOutlinePx", String.valueOf(s.textOutlinePx));
            p.setProperty("textOffsetYPct", String.valueOf(s.textOffsetYPct));
        } else if (it.qrSpec != null) {
            QrSpec q = it.qrSpec;
            p.setProperty("kind", "QR");
            p.setProperty("qrType", q.qrType != null ? q.qrType : "Auto-Detect");
            p.setProperty("value", q.value != null ? q.value : "");
            p.setProperty("caption", q.caption != null ? q.caption : "");
            p.setProperty("logoPath", q.logoPath != null ? q.logoPath : "");
            p.setProperty("logoLabel", q.logoLabel != null ? q.logoLabel : "No center image selected");
            p.setProperty("fgColor", String.valueOf(q.fgColor != null ? q.fgColor.getRGB() : Color.BLACK.getRGB()));
            p.setProperty("bgColor", String.valueOf(q.bgColor != null ? q.bgColor.getRGB() : Color.WHITE.getRGB()));
        } else if (it.barcodeSpec != null) {
            BarcodeSpec b = it.barcodeSpec;
            p.setProperty("kind", "BARCODE");
            p.setProperty("code", b.code != null ? b.code : "");
            p.setProperty("caption", b.caption != null ? b.caption : "");
            p.setProperty("barHeight", String.valueOf(b.barHeight));
        } else if (it.badgeSpec != null) {
            BadgeSpec b = it.badgeSpec;
            p.setProperty("kind", "BADGE");
            p.setProperty("topText", b.topText != null ? b.topText : "");
            p.setProperty("bottomText", b.bottomText != null ? b.bottomText : "");
            p.setProperty("fontFamily", b.fontFamily != null ? b.fontFamily : "Segoe UI");
            p.setProperty("logoName", b.logoName != null ? b.logoName : "No logo selected");
            p.setProperty("textColor", String.valueOf(b.textColor != null ? b.textColor.getRGB() : Color.WHITE.getRGB()));
            p.setProperty("badgeColor", String.valueOf(b.badgeColor != null ? b.badgeColor.getRGB() : StudioTheme.ACCENT.getRGB()));
            p.setProperty("borderColor", String.valueOf(b.borderColor != null ? b.borderColor.getRGB() : Color.WHITE.getRGB()));
            p.setProperty("logoScalePct", String.valueOf(b.logoScalePct));
        } else if (it.batchLabelSpec != null) {
            BatchLabelSpec b = it.batchLabelSpec;
            p.setProperty("kind", "BATCH_LABEL");
            p.setProperty("text", b.text != null ? b.text : "");
            p.setProperty("fontFamily", b.fontFamily != null ? b.fontFamily : "Segoe UI");
            p.setProperty("bgColor", String.valueOf(b.bgColor != null ? b.bgColor.getRGB() : Color.WHITE.getRGB()));
            p.setProperty("fgColor", String.valueOf(b.fgColor != null ? b.fgColor.getRGB() : new Color(25, 25, 25).getRGB()));
            p.setProperty("fontSize", String.valueOf(b.fontSize));
        }
        return p;
    }

    static BufferedImage auxImageForItem(PhotoItem it) {
        if (it == null) return null;
        if (it.shapeSpec != null) return it.shapeSpec.sourceImg;
        if (it.qrSpec != null) return it.qrSpec.centerLogo;
        if (it.badgeSpec != null) return it.badgeSpec.logoImg;
        return null;
    }

    static void decodeItemSpecs(PhotoItem it, Properties p, BufferedImage auxImg) {
        if (it == null || p == null) return;
        String kind = p.getProperty("kind", "");
        switch (kind) {
            case "TEXT" -> {
                TextSpec t = new TextSpec();
                t.text = p.getProperty("text", "TEXT");
                t.fontFamily = p.getProperty("fontFamily", "Segoe UI");
                t.textColor = parseArgb(p.getProperty("textColor"), Color.WHITE);
                t.gradEndColor = parseArgb(p.getProperty("gradEndColor"), StudioTheme.ACCENT);
                t.outlineColor = parseArgb(p.getProperty("outlineColor"), Color.BLACK);
                t.gradient = Boolean.parseBoolean(p.getProperty("gradient", "false"));
                t.bold = Boolean.parseBoolean(p.getProperty("bold", "true"));
                t.italic = Boolean.parseBoolean(p.getProperty("italic", "false"));
                t.fontSize = parseIntSafe(p.getProperty("fontSize"), 110);
                t.outlinePx = parseIntSafe(p.getProperty("outlinePx"), 10);
                it.textSpec = t;
            }
            case "SHAPE" -> {
                ShapeSpec s = new ShapeSpec();
                s.shapeKind = p.getProperty("shapeKind", "Circle");
                s.fillModeIdx = parseIntSafe(p.getProperty("fillModeIdx"), 0);
                s.borderPx = parseIntSafe(p.getProperty("borderPx"), 10);
                s.zoomPct = parseIntSafe(p.getProperty("zoomPct"), 100);
                s.wPct = parseIntSafe(p.getProperty("wPct"), 100);
                s.hPct = parseIntSafe(p.getProperty("hPct"), 100);
                s.cornerPct = parseIntSafe(p.getProperty("cornerPct"), 22);
                s.sides = parseIntSafe(p.getProperty("sides"), 6);
                s.rotDeg = parseIntSafe(p.getProperty("rotDeg"), 0);
                try { s.panX = Double.parseDouble(p.getProperty("panX", "0")); } catch (Exception e) { s.panX = 0; }
                try { s.panY = Double.parseDouble(p.getProperty("panY", "0")); } catch (Exception e) { s.panY = 0; }
                s.fillColor = parseArgb(p.getProperty("fillColor"), StudioTheme.ACCENT);
                s.borderColor = parseArgb(p.getProperty("borderColor"), Color.WHITE);
                s.text = p.getProperty("text", "");
                s.textFont = p.getProperty("textFont", "Segoe UI");
                s.textColor = parseArgb(p.getProperty("textColor"), Color.WHITE);
                s.textOutlineColor = parseArgb(p.getProperty("textOutlineColor"), Color.BLACK);
                s.textSize = parseIntSafe(p.getProperty("textSize"), 54);
                s.textOutlinePx = parseIntSafe(p.getProperty("textOutlinePx"), 4);
                s.textOffsetYPct = parseIntSafe(p.getProperty("textOffsetYPct"), 0);
                s.sourceImg = auxImg;
                it.shapeSpec = s;
            }
            case "QR" -> {
                QrSpec q = new QrSpec();
                q.qrType = p.getProperty("qrType", "Auto-Detect");
                q.value = p.getProperty("value", "");
                q.caption = p.getProperty("caption", "");
                String lp = p.getProperty("logoPath", "");
                q.logoPath = lp.isEmpty() ? null : lp;
                q.logoLabel = p.getProperty("logoLabel", "No center image selected");
                q.fgColor = parseArgb(p.getProperty("fgColor"), Color.BLACK);
                q.bgColor = parseArgb(p.getProperty("bgColor"), Color.WHITE);
                q.centerLogo = auxImg;
                it.qrSpec = q;
            }
            case "BARCODE" -> {
                BarcodeSpec b = new BarcodeSpec();
                b.code = p.getProperty("code", "");
                b.caption = p.getProperty("caption", "");
                b.barHeight = parseIntSafe(p.getProperty("barHeight"), 130);
                it.barcodeSpec = b;
            }
            case "BADGE" -> {
                BadgeSpec b = new BadgeSpec();
                b.topText = p.getProperty("topText", "");
                b.bottomText = p.getProperty("bottomText", "");
                b.fontFamily = p.getProperty("fontFamily", "Segoe UI");
                b.logoName = p.getProperty("logoName", "No logo selected");
                b.textColor = parseArgb(p.getProperty("textColor"), Color.WHITE);
                b.badgeColor = parseArgb(p.getProperty("badgeColor"), StudioTheme.ACCENT);
                b.borderColor = parseArgb(p.getProperty("borderColor"), Color.WHITE);
                b.logoImg = auxImg;
                b.logoScalePct = parseIntSafe(p.getProperty("logoScalePct"), 92);
                it.badgeSpec = b;
            }
            case "BATCH_LABEL" -> {
                BatchLabelSpec b = new BatchLabelSpec();
                b.text = p.getProperty("text", "LABEL");
                b.fontFamily = p.getProperty("fontFamily", "Segoe UI");
                b.bgColor = parseArgb(p.getProperty("bgColor"), Color.WHITE);
                b.fgColor = parseArgb(p.getProperty("fgColor"), new Color(25, 25, 25));
                b.fontSize = parseIntSafe(p.getProperty("fontSize"), 54);
                it.batchLabelSpec = b;
            }
            default -> {}
        }
    }

    private static Color parseArgb(String raw, Color fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try { return new Color(Integer.parseInt(raw.trim()), true); }
        catch (Exception e) { return fallback; }
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try { return Integer.parseInt(raw.trim()); }
        catch (Exception e) { return fallback; }
    }

    private static final String APP_VERSION = AutoUpdater.CURRENT_VERSION;
    private static final Map<String, String> PAPER_DIMS = new LinkedHashMap<>();
    static {
        PAPER_DIMS.put("A4", "210 × 297 mm");
        PAPER_DIMS.put("A3", "297 × 420 mm");
        PAPER_DIMS.put("A3+", "329 × 483 mm");
        PAPER_DIMS.put("Letter", "216 × 279 mm");
        PAPER_DIMS.put("Tabloid", "279 × 432 mm");
        PAPER_DIMS.put("12x12", "305 × 305 mm");
        PAPER_DIMS.put("12x18", "305 × 457 mm");
        PAPER_DIMS.put("13x19", "330 × 483 mm");
    }

    private final LicenseManager licenseManager = new LicenseManager();
    private final StickerEngine engine = new StickerEngine(300);
    private final List<PhotoItem> loadedPhotos = new ArrayList<>();
    private final Deque<List<PhotoItem>> undoStack = new ArrayDeque<>();
    private final Deque<List<PhotoItem>> redoStack = new ArrayDeque<>();
    private final File outputDir = initOutputDir();

    private static File initOutputDir() {
        File local = new File("output");
        if (local.mkdirs() || (local.exists() && local.canWrite()))
            return local;
        File docs = new File(System.getProperty("user.home"), "Documents/StickerStudioPro_Output");
        docs.mkdirs();
        return docs;
    }

    private final AtomicInteger processGen = new AtomicInteger(0);

    private List<StickerEngine.SheetPage> multiPages = new ArrayList<>();
    private List<StickerEngine.Item> lastTemplates = new ArrayList<>();
    private List<Integer> lastItemToPhotoIdx = new ArrayList<>();
    private int currentPageIdx = 0;
    private List<StickerEngine.Placement> manualPlacements = new ArrayList<>();
    private BufferedImage sheetImg;
    private BufferedImage previewImg;
    private List<List<Point2D.Double>> sheetPolys = new ArrayList<>();
    private int pageW, pageH;

    // Controls
    private JPanel photosContainer;
    private boolean syncingCanvasSize = false;
    private boolean dirty = false;
    private boolean autoSaveEnabled = true;
    private javax.swing.Timer autoSaveTimer;
    private JPanel customSizeRows;
    private JLabel lblPhotoCount, lblStatus, lblStatusDot, lblZoom, lblPageInfo, lblSheetSpec, lblUsageBadge;
    private JProgressBar progressBar;
    private StudioButton btnUndo, btnRedo, btnSave, btnAutoSave;
    private JComboBox<String> cmbMode, cmbJoin, cmbPreset, cmbDpi, cmbPdfColor;
    private String placementMode = "Automatic";
    private StudioSegmentedControl segPlacement;
    private JSpinner spnAlpha, spnBg, spnMinArea, spnOffset, spnSmooth, spnBleed, spnSpacing, spnMargin, spnCustomW,
            spnCustomH;
    private StudioToggle chkFillHoles, chkRegMarks, chkSheetMode, chkAutoRotate, chkFillSpace, chkMirrorPrint;
    private StudioButton btnLicense, btnPrevPage, btnNextPage, btnRotateSelected, btnFlipHSelected, btnFlipVSelected;
    private String finishMode = "Normal";
    private JComboBox<String> cmbFinish, cmbCutColor;
    private Color cutlinePreviewColor = new Color(236, 72, 153); // Magenta default
    private JPanel recoveryBanner;
    private JPanel updateBanner;
    private JLabel lblUpdateText;
    private StudioButton btnUpdateNow;
    private AutoUpdater.UpdateInfo pendingUpdate;
    private static final File RECOVERY_FILE = new File(new File(System.getProperty("user.home"), ".sticker_studio_pro"), "recovery.ssp");
    private Integer snapGuideX = null, snapGuideY = null;
    private StudioButton btnAutoAlign, btnFillSpace, btnCanvasSize;
    private final List<StudioBadge> proBadges = new ArrayList<>();
    private CanvasPanel canvasPanel;
    private int selectedStickerIdx = -1;
    private final Set<Integer> lockedStickerIndices = new HashSet<>();
    private JPanel layersListPanel;
    private JSpinner spnPosX, spnPosY, spnPosW, spnPosH;
    private boolean syncingPosInspector = false;
    private JLabel lblSelectedLayerInfo;

    private double canvasScale = 1.0;
    private double panX = 0, panY = 0;

    public StickerStudioApp() {
        super("Sticker Studio Pro v" + APP_VERSION);
        StudioTheme.applyGlobalDefaults();
        outputDir.mkdirs();
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(1400, 880);
        setMinimumSize(new Dimension(1120, 700));
        try {
            File iconFile = new File("static/app_icon.png");
            if (iconFile.exists()) {
                setIconImage(javax.imageio.ImageIO.read(iconFile));
            }
        } catch (Exception ignored) {
        }

        getContentPane().setBackground(StudioTheme.BG_CANVAS);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);
        add(buildLeftRail(), BorderLayout.WEST);
        add(buildCenterViewport(), BorderLayout.CENTER);
        add(buildRightInspector(), BorderLayout.EAST);

        bindShortcuts();
        loadPreferences();
        initAutoSave();
        initFontWatcher();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                handleWindowClosing();
            }
        });
        refreshLicenseUI();
        updateSheetSpecBadge();
        setLocationRelativeTo(null);
    }

    private void bindShortcuts() {
        JRootPane root = getRootPane();
        InputMap im = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = root.getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.CTRL_DOWN_MASK), "open");
        am.put("open", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                openFiles();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_V, InputEvent.CTRL_DOWN_MASK), "pasteImageOrUrl");
        am.put("pasteImageOrUrl", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                Component fo = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
                if (fo instanceof javax.swing.text.JTextComponent) return;
                pasteFromClipboardAction();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK), "savePng");
        am.put("savePng", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                performManualSave();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                "saveAsPng");
        am.put("saveAsPng", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                openSaveAsDialog();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                "toggleAutoSave");
        am.put("toggleAutoSave", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                toggleAutoSave();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.CTRL_DOWN_MASK), "printSheet");
        am.put("printSheet", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                printCurrentSheet();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.CTRL_DOWN_MASK), "exportZip");
        am.put("exportZip", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                exportZip();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK), "zoomFit");
        am.put("zoomFit", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                zoomFit();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_1, InputEvent.CTRL_DOWN_MASK), "zoom100");
        am.put("zoom100", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                setZoomCentered(1.0);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_2, InputEvent.CTRL_DOWN_MASK), "zoom200");
        am.put("zoom200", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                setZoomCentered(2.0);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, InputEvent.CTRL_DOWN_MASK), "zoomIn");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, InputEvent.CTRL_DOWN_MASK), "zoomIn");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, InputEvent.CTRL_DOWN_MASK), "zoomIn");
        am.put("zoomIn", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                setZoomCentered(canvasScale * 1.25);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, InputEvent.CTRL_DOWN_MASK), "zoomOut");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, InputEvent.CTRL_DOWN_MASK), "zoomOut");
        am.put("zoomOut", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                setZoomCentered(canvasScale / 1.25);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0), "shortcutsHelp");
        am.put("shortcutsHelp", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                openShortcutsCheatSheet();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, 0), "rotateSelected");
        am.put("rotateSelected", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                rotateSelectedSticker();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F, 0), "flipHSelected");
        am.put("flipHSelected", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                flipSelectedSticker(true, false);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_V, 0), "flipVSelected");
        am.put("flipVSelected", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                flipSelectedSticker(false, true);
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK), "undo");
        am.put("undo", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                performUndo();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, InputEvent.CTRL_DOWN_MASK), "redo");
        am.put("redo", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                performRedo();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK), "duplicateSticker");
        am.put("duplicateSticker", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                duplicateSelectedSticker();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "deleteSticker");
        am.put("deleteSticker", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                deleteSelectedSticker();
            }
        });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0), "deleteSticker");
    }

    // ── Header Bar ───────────────────────────────────────────────────
    private JPanel buildHeader() {
        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 16, 10, 16)));

        // Brand mark + title + version badge
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(buildBrandIcon(28));

        JLabel title = new JLabel("Sticker Studio Pro");
        title.setForeground(StudioTheme.TEXT_PRIMARY);
        title.setFont(StudioTheme.FONT_TITLE);
        left.add(title);

        StudioBadge ver = new StudioBadge("v2.0", StudioTheme.BG_CARD, StudioTheme.TEXT_SECONDARY, StudioTheme.BORDER);
        left.add(ver);

        // Right toolbar actions
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.setOpaque(false);

        StudioButton btnBgRem = new StudioButton("BG Cut", IconKind.MAGIC, ButtonVariant.SECONDARY);
        btnBgRem.setMargin(new Insets(0, 8, 0, 8));
        btnBgRem.setToolTipText("Background Remover Studio (Pro)");
        btnBgRem.addActionListener(e -> openBgRemover());

        StudioButton btnEnh = new StudioButton("FX", IconKind.SPARKLE, ButtonVariant.SECONDARY);
        btnEnh.setMargin(new Insets(0, 8, 0, 8));
        btnEnh.setToolTipText("Enhancer & Effects Studio (Pro)");
        btnEnh.addActionListener(e -> openEnhancer());

        StudioButton btnOut = new StudioButton("", IconKind.FOLDER, ButtonVariant.GHOST);
        btnOut.setPreferredSize(new Dimension(30, 30));
        btnOut.setMargin(new Insets(0, 0, 0, 0));
        btnOut.setToolTipText("Open output folder");
        btnOut.addActionListener(e -> openOutputFolder());

        btnLicense = new StudioButton("License", IconKind.KEY, ButtonVariant.SECONDARY);
        btnLicense.setPreferredSize(new Dimension(92, 30));
        btnLicense.setMargin(new Insets(0, 8, 0, 8));
        btnLicense.setToolTipText("View or activate Pro license key");
        btnLicense.addActionListener(e -> openLicenseDialog());

        StudioButton btnAbout = new StudioButton("", IconKind.INFO, ButtonVariant.GHOST);
        btnAbout.setToolTipText("About & Shortcuts");
        btnAbout.setPreferredSize(new Dimension(30, 30));
        btnAbout.setMargin(new Insets(0, 0, 0, 0));
        btnAbout.addActionListener(e -> openAboutDialog());

        StudioButton btnAdd = new StudioButton("Add Photos", IconKind.PLUS, ButtonVariant.PRIMARY);
        btnAdd.setMargin(new Insets(0, 10, 0, 10));
        btnAdd.setToolTipText("Add sticker images (Ctrl+O)");
        btnAdd.addActionListener(e -> openFiles());

        btnUndo = iconBtn(IconKind.UNDO, "Undo (Ctrl+Z)");
        btnUndo.setEnabled(false);
        btnUndo.addActionListener(e -> performUndo());
        btnRedo = iconBtn(IconKind.REDO, "Redo (Ctrl+Y)");
        btnRedo.setEnabled(false);
        btnRedo.addActionListener(e -> performRedo());

        btnSave = new StudioButton("Save", IconKind.SAVE, ButtonVariant.SECONDARY);
        btnSave.setPreferredSize(new Dimension(74, 30));
        btnSave.setMargin(new Insets(0, 8, 0, 8));
        btnSave.setToolTipText("Save & choose file extension (PDF, PNG, JPG, BMP, SVG, DXF, ZIP) · Ctrl+Shift+S");
        btnSave.addActionListener(e -> openSaveAsDialog());

        btnAutoSave = new StudioButton("Auto", IconKind.SAVE, ButtonVariant.ACCENT_SOFT);
        btnAutoSave.setPreferredSize(new Dimension(72, 30));
        btnAutoSave.setMargin(new Insets(0, 8, 0, 8));
        btnAutoSave.setToolTipText("Auto-Save: ON — Click or press Ctrl+Shift+A to toggle");
        btnAutoSave.addActionListener(e -> toggleAutoSave());

        StudioButton btnText = new StudioButton("Text", IconKind.PLUS, ButtonVariant.SECONDARY);
        btnText.setMargin(new Insets(0, 8, 0, 8));
        btnText.setToolTipText("Create a custom die-cut Text / Label sticker");
        btnText.addActionListener(e -> openTextStickerDialog());

        StudioButton btnShape = new StudioButton("Shapes", IconKind.FILL, ButtonVariant.SECONDARY);
        btnShape.setMargin(new Insets(0, 8, 0, 8));
        btnShape.setToolTipText("Custom Shape Studio: 13 shapes, solid/border-only, drag & zoom, Undo");
        btnShape.addActionListener(e -> openShapeCropDialog());

        StudioButton btnCost = new StudioButton("More", IconKind.SLIDERS, ButtonVariant.GHOST);
        btnCost.setMargin(new Insets(0, 8, 0, 8));
        btnCost.setToolTipText("More tools: QR Code, URL/Pinterest, Paste (Ctrl+V), Barcode, Logo Badge, Preflight & Updates");
        btnCost.addActionListener(e -> showMoreToolsMenu(btnCost));

        right.add(btnUndo);
        right.add(btnRedo);
        right.add(btnSave);
        right.add(btnAutoSave);
        right.add(Box.createHorizontalStrut(4));
        right.add(btnText);
        right.add(btnShape);
        right.add(btnBgRem);
        right.add(btnEnh);
        right.add(btnCost);
        right.add(btnOut);
        right.add(Box.createHorizontalStrut(4));
        right.add(btnLicense);
        right.add(btnAbout);
        right.add(Box.createHorizontalStrut(4));
        right.add(btnAdd);

        hdr.add(left, BorderLayout.WEST);
        hdr.add(right, BorderLayout.EAST);
        return hdr;
    }

    private JLabel buildBrandIcon(int size) {
        try {
            File iconFile = new File("static/app_icon.png");
            if (iconFile.exists()) {
                Image img = javax.imageio.ImageIO.read(iconFile).getScaledInstance(size, size, Image.SCALE_SMOOTH);
                return new JLabel(new ImageIcon(img));
            }
        } catch (Exception ignored) {
        }
        JLabel badge = new JLabel(new VectorIcon(IconKind.SCISSORS, 16, Color.WHITE)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                g2.setColor(StudioTheme.ACCENT);
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setPreferredSize(new Dimension(size, size));
        badge.setHorizontalAlignment(SwingConstants.CENTER);
        return badge;
    }

    // ── Left Rail: Photos Queue ──────────────────────────────────────
    private JPanel buildLeftRail() {
        JPanel rail = new JPanel(new BorderLayout());
        rail.setPreferredSize(new Dimension(314, 0));
        rail.setBackground(StudioTheme.BG_PANEL);
        rail.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, StudioTheme.BORDER));

        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.setBorder(new EmptyBorder(12, 12, 10, 12));

        JPanel hdrRow = new JPanel(new BorderLayout());
        hdrRow.setOpaque(false);

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        titleRow.setOpaque(false);
        JLabel hdr = new JLabel("PHOTOS");
        hdr.setFont(StudioTheme.FONT_MICRO);
        hdr.setForeground(StudioTheme.TEXT_SECONDARY);
        lblPhotoCount = new JLabel("0");
        lblPhotoCount.setFont(StudioTheme.FONT_MICRO);
        lblPhotoCount.setForeground(StudioTheme.ACCENT_HOVER);
        titleRow.add(hdr);
        titleRow.add(lblPhotoCount);

        StudioButton btnClear = new StudioButton("Clear", IconKind.TRASH, ButtonVariant.GHOST);
        btnClear.setFont(StudioTheme.FONT_SMALL);
        btnClear.setPreferredSize(new Dimension(68, 26));
        btnClear.setMargin(new Insets(0, 6, 0, 6));
        btnClear.addActionListener(e -> clearAllPhotos());
        hdrRow.add(titleRow, BorderLayout.WEST);
        hdrRow.add(btnClear, BorderLayout.EAST);

        // Batch resize all photos in one click
        JPanel batchRow = new JPanel(new BorderLayout(6, 0));
        batchRow.setOpaque(false);
        JLabel batchLbl = new JLabel("Set all sizes:");
        batchLbl.setFont(StudioTheme.FONT_MICRO);
        batchLbl.setForeground(StudioTheme.TEXT_MUTED);
        JComboBox<String> cmbBatchSize = StudioTheme.createComboBox(
                new String[] { "30 mm", "50 mm", "75 mm", "100 mm", "Original", "Custom mm" }, "50 mm");
        cmbBatchSize.setFont(StudioTheme.FONT_SMALL);
        cmbBatchSize.setPreferredSize(new Dimension(102, 24));
        cmbBatchSize.setToolTipText("Apply this width to all loaded photos at once");
        cmbBatchSize.addActionListener(e -> {
            if (loadedPhotos.isEmpty())
                return;
            String sel = (String) cmbBatchSize.getSelectedItem();
            Double target;
            if ("30 mm".equals(sel))
                target = 30.0;
            else if ("50 mm".equals(sel))
                target = 50.0;
            else if ("75 mm".equals(sel))
                target = 75.0;
            else if ("100 mm".equals(sel))
                target = 100.0;
            else if ("Original".equals(sel))
                target = null;
            else if ("Custom mm".equals(sel)) {
                String ans = JOptionPane.showInputDialog(this, "Set width (mm) for ALL photos:", "50.0");
                if (ans == null || ans.isBlank())
                    return; // Cancelled — do NOT modify photos!
                try {
                    double v = Double.parseDouble(ans.trim());
                    if (v <= 0)
                        return;
                    target = v;
                } catch (NumberFormatException ex) {
                    setStatus("Invalid width entered — batch resize cancelled", StudioTheme.WARNING);
                    return;
                }
            } else {
                return;
            }
            pushUndo();
            for (PhotoItem it : loadedPhotos) {
                it.sizeMode = sel;
                it.targetWMm = target;
            }
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Resized all " + loadedPhotos.size() + " photo(s) to "
                    + (target != null ? target + " mm" : "Original"), StudioTheme.SUCCESS);
        });
        batchRow.add(batchLbl, BorderLayout.WEST);
        batchRow.add(cmbBatchSize, BorderLayout.EAST);

        top.add(hdrRow, BorderLayout.NORTH);
        top.add(batchRow, BorderLayout.SOUTH);

        photosContainer = new JPanel();
        photosContainer.setLayout(new BoxLayout(photosContainer, BoxLayout.Y_AXIS));
        photosContainer.setOpaque(false);
        photosContainer.setBorder(new EmptyBorder(2, 10, 10, 10));

        JScrollPane sp = new JScrollPane(photosContainer);
        StudioTheme.styleScrollPane(sp);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 12, 12, 12)));
        StudioButton addMore = new StudioButton("Add Photos", IconKind.PLUS, ButtonVariant.ACCENT_SOFT);
        addMore.setPreferredSize(new Dimension(0, 34));
        addMore.addActionListener(e -> openFiles());
        footer.add(addMore, BorderLayout.CENTER);

        rail.add(top, BorderLayout.NORTH);
        rail.add(sp, BorderLayout.CENTER);
        rail.add(footer, BorderLayout.SOUTH);

        renderPhotosList();
        return rail;
    }

    // ── Center Viewport: Toolbar + Canvas + Status Bar ───────────────
    private JPanel buildCenterViewport() {
        JPanel center = new JPanel(new BorderLayout());
        center.setBackground(StudioTheme.BG_CANVAS);

        // Toolbar
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(StudioTheme.BG_SHELL);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(6, 12, 6, 12)));

        // Left: Zoom controls
        JPanel leftTools = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftTools.setOpaque(false);
        StudioButton btnZoomOut = iconBtn(IconKind.ZOOM_OUT, "Zoom Out");
        btnZoomOut.addActionListener(e -> {
            canvasScale = Math.max(0.05, canvasScale / 1.25);
            updateZoomLabel();
            canvasPanel.repaint();
        });
        lblZoom = new JLabel("100%", SwingConstants.CENTER);
        lblZoom.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblZoom.setForeground(StudioTheme.TEXT_SECONDARY);
        lblZoom.setPreferredSize(new Dimension(48, 28));
        lblZoom.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        lblZoom.setToolTipText("Click for zoom presets (25% – 400%, Fit, 100%)");
        lblZoom.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { showZoomMenu(lblZoom); }
        });
        StudioButton btnZoomIn = iconBtn(IconKind.ZOOM_IN, "Zoom In");
        btnZoomIn.addActionListener(e -> {
            canvasScale = Math.min(5.0, canvasScale * 1.25);
            updateZoomLabel();
            canvasPanel.repaint();
        });
        StudioButton btnFit = new StudioButton("Fit", IconKind.FIT, ButtonVariant.GHOST);
        btnFit.setFont(StudioTheme.FONT_SMALL);
        btnFit.setMargin(new Insets(0, 6, 0, 6));
        btnFit.setPreferredSize(new Dimension(64, 28));
        btnFit.setToolTipText("Zoom to fit (Ctrl+0)");
        btnFit.addActionListener(e -> zoomFit());
        cmbFinish = StudioTheme.createComboBox(new String[] { "Normal", "Matte", "Glossy", "Holographic" }, "Normal");
        cmbFinish.setFont(StudioTheme.FONT_SMALL);
        cmbFinish.setPreferredSize(new Dimension(92, 26));
        cmbFinish.setToolTipText("Preview vinyl finish overlay (Normal / Matte / Glossy / Holographic)");
        cmbFinish.addActionListener(e -> {
            finishMode = String.valueOf(cmbFinish.getSelectedItem());
            canvasPanel.repaint();
        });
        leftTools.add(btnZoomOut);
        leftTools.add(lblZoom);
        leftTools.add(btnZoomIn);
        leftTools.add(btnFit);
        leftTools.add(toolbarDivider());
        leftTools.add(cmbFinish);

        // Center: Multi-page switcher
        JPanel midTools = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        midTools.setOpaque(false);
        btnPrevPage = iconBtn(IconKind.CHEVRON_LEFT, "Previous Page");
        btnPrevPage.addActionListener(e -> showPage(currentPageIdx - 1));
        lblPageInfo = new JLabel("Page 1 / 1", SwingConstants.CENTER);
        lblPageInfo.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblPageInfo.setForeground(StudioTheme.TEXT_PRIMARY);
        lblPageInfo.setPreferredSize(new Dimension(76, 28));
        btnNextPage = iconBtn(IconKind.CHEVRON_RIGHT, "Next Page");
        btnNextPage.addActionListener(e -> showPage(currentPageIdx + 1));
        btnPrevPage.setEnabled(false);
        btnNextPage.setEnabled(false);
        midTools.add(btnPrevPage);
        midTools.add(lblPageInfo);
        midTools.add(btnNextPage);
        btnCanvasSize = new StudioButton("A4 · 210×297", IconKind.LAYERS, ButtonVariant.SECONDARY);
        btnCanvasSize.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnCanvasSize.setMargin(new Insets(0, 8, 0, 8));
        btnCanvasSize.setPreferredSize(new Dimension(126, 28));
        btnCanvasSize.setToolTipText("Click to edit canvas / paper size, orientation, and DPI");
        btnCanvasSize.addActionListener(e -> openCanvasSizeDialog());

        // Right: Placement mode + Sticker transforms
        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightTools.setOpaque(false);
        segPlacement = new StudioSegmentedControl(new String[] { "Auto", "Manual" }, idx -> {
            placementMode = idx == 1 ? "Manual (Drag)" : "Automatic";
            if ("Automatic".equals(placementMode))
                manualPlacements.clear();
            runProcessing();
        });
        segPlacement.setPreferredSize(new Dimension(148, 28));

        btnRotateSelected = iconBtn(IconKind.ROTATE, "Rotate selected sticker 90° (R)");
        btnRotateSelected.addActionListener(e -> rotateSelectedSticker());
        btnFlipHSelected = iconBtn(IconKind.FLIP_H, "Flip selected horizontally (F)");
        btnFlipHSelected.addActionListener(e -> flipSelectedSticker(true, false));
        btnFlipVSelected = iconBtn(IconKind.FLIP_V, "Flip selected vertically (V)");
        btnFlipVSelected.addActionListener(e -> flipSelectedSticker(false, true));
        btnAutoAlign = iconBtn(IconKind.ALIGN, "Center & align cutlines symmetrically");
        btnAutoAlign.addActionListener(e -> autoAlignCurrentPage());
        btnFillSpace = new StudioButton("Fill Space", IconKind.FILL, ButtonVariant.ACCENT_SOFT);
        btnFillSpace.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnFillSpace.setMargin(new Insets(0, 8, 0, 8));
        btnFillSpace.setPreferredSize(new Dimension(108, 28));
        btnFillSpace.setToolTipText("Fill remaining paper space with extra copies");
        btnFillSpace.addActionListener(e -> fillCurrentPageSpace());

        rightTools.add(segPlacement);
        rightTools.add(toolbarDivider());
        rightTools.add(btnRotateSelected);
        rightTools.add(btnFlipHSelected);
        rightTools.add(btnFlipVSelected);
        rightTools.add(btnAutoAlign);
        rightTools.add(toolbarDivider());
        rightTools.add(btnFillSpace);

        bar.add(leftTools, BorderLayout.WEST);
        bar.add(midTools, BorderLayout.CENTER);
        bar.add(rightTools, BorderLayout.EAST);

        // Canvas
        canvasPanel = new CanvasPanel();

        // Thin animated progress bar for background cutline processing
        progressBar = new JProgressBar();
        progressBar.setIndeterminate(true);
        progressBar.setBorderPainted(false);
        progressBar.setPreferredSize(new Dimension(0, 3));
        progressBar.setBackground(StudioTheme.BG_SHELL);
        progressBar.setForeground(StudioTheme.CYAN);
        progressBar.setVisible(false);

        JPanel topStack = new JPanel(new BorderLayout());
        topStack.setOpaque(false);
        topStack.add(bar, BorderLayout.CENTER);
        topStack.add(progressBar, BorderLayout.SOUTH);

        recoveryBanner = buildRecoveryBanner();
        updateBanner = buildUpdateBanner();
        JPanel bannerStack = new JPanel();
        bannerStack.setLayout(new BoxLayout(bannerStack, BoxLayout.Y_AXIS));
        bannerStack.setOpaque(false);
        bannerStack.add(updateBanner);
        bannerStack.add(recoveryBanner);

        JPanel northWrap = new JPanel(new BorderLayout());
        northWrap.setOpaque(false);
        northWrap.add(topStack, BorderLayout.NORTH);
        northWrap.add(bannerStack, BorderLayout.SOUTH);

        // Silent background update check (non-blocking)
        startBackgroundUpdateCheck(false);

        // Status Bar
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(StudioTheme.BG_SHELL);
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(6, 14, 6, 14)));

        JPanel statusLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        statusLeft.setOpaque(false);
        lblStatusDot = new JLabel("●");
        lblStatusDot.setFont(StudioTheme.font(Font.PLAIN, 10f));
        lblStatusDot.setForeground(StudioTheme.SUCCESS);
        lblStatus = new JLabel("Ready — Add photos to begin");
        lblStatus.setFont(StudioTheme.FONT_SMALL);
        lblStatus.setForeground(StudioTheme.TEXT_SECONDARY);
        lblStatus.setBorder(new EmptyBorder(0, 0, 0, 12));
        statusLeft.add(lblStatusDot);
        statusLeft.add(lblStatus);

        JPanel statusRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        statusRight.setOpaque(false);
        lblUsageBadge = new StudioBadge("—", StudioTheme.ACCENT_SOFT, StudioTheme.ACCENT_HOVER, new Color(79, 82, 175));
        lblSheetSpec = new StudioBadge("A4 · 300 DPI", StudioTheme.BG_CARD, StudioTheme.TEXT_SECONDARY,
                StudioTheme.BORDER);
        lblSheetSpec.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        lblSheetSpec.setToolTipText("Click to edit canvas size & DPI");
        lblSheetSpec.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                openCanvasSizeDialog();
            }
        });
        statusRight.add(lblUsageBadge);
        statusRight.add(lblSheetSpec);

        statusBar.add(statusLeft, BorderLayout.WEST);
        statusBar.add(statusRight, BorderLayout.EAST);

        center.add(northWrap, BorderLayout.NORTH);
        center.add(canvasPanel, BorderLayout.CENTER);
        center.add(statusBar, BorderLayout.SOUTH);
        return center;
    }

    // ── Right Inspector: Properties | Export Tabs ────────────────────
    private JPanel buildRightInspector() {
        JPanel inspector = new JPanel(new BorderLayout());
        inspector.setPreferredSize(new Dimension(318, 0));
        inspector.setBackground(StudioTheme.BG_PANEL);
        inspector.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));

        CardLayout cardLayout = new CardLayout();
        JPanel deck = new JPanel(cardLayout);
        deck.setOpaque(false);

        JPanel tabBar = new JPanel(new BorderLayout());
        tabBar.setOpaque(false);
        tabBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 12, 10, 12)));
        StudioSegmentedControl tabs = new StudioSegmentedControl(new String[] { "Properties", "Layers", "Export" }, idx -> {
            String key = idx == 0 ? "props" : (idx == 1 ? "layers" : "export");
            cardLayout.show(deck, key);
            if (idx == 1) refreshLayersPanel();
        });
        tabBar.add(tabs, BorderLayout.CENTER);

        deck.add(buildPropertiesTab(), "props");
        deck.add(buildLayersTab(), "layers");
        deck.add(buildExportTab(), "export");

        inspector.add(tabBar, BorderLayout.NORTH);
        inspector.add(deck, BorderLayout.CENTER);
        return inspector;
    }

    // ── Layers Tab: Exact X/Y/W/H Inspector + Z-Order Stack ──────────
    private JPanel buildLayersTab() {
        JPanel wrap = new JPanel(new BorderLayout(0, 0));
        wrap.setOpaque(false);

        // Top: Exact X / Y / W / H Position Editor (mm)
        JPanel posBox = new JPanel();
        posBox.setLayout(new BoxLayout(posBox, BoxLayout.Y_AXIS));
        posBox.setOpaque(false);
        posBox.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 12, 12, 12)));

        JLabel hdr = new JLabel("TRANSFORM (MM)");
        hdr.setFont(StudioTheme.FONT_MICRO);
        hdr.setForeground(StudioTheme.TEXT_MUTED);
        hdr.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblSelectedLayerInfo = new JLabel("No sticker selected");
        lblSelectedLayerInfo.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblSelectedLayerInfo.setForeground(StudioTheme.TEXT_SECONDARY);
        lblSelectedLayerInfo.setAlignmentX(Component.LEFT_ALIGNMENT);

        spnPosX = StudioTheme.createSpinner(0.0, 0.0, 2000.0, 0.5);
        spnPosY = StudioTheme.createSpinner(0.0, 0.0, 2000.0, 0.5);
        spnPosW = StudioTheme.createSpinner(50.0, 5.0, 2000.0, 0.5);
        spnPosH = StudioTheme.createSpinner(50.0, 5.0, 2000.0, 0.5);
        for (JSpinner sp : new JSpinner[] { spnPosX, spnPosY, spnPosW, spnPosH }) {
            sp.setPreferredSize(new Dimension(78, 26));
        }

        JPanel grid = new JPanel(new GridLayout(2, 2, 8, 6));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.add(compactCoord("X", spnPosX));
        grid.add(compactCoord("Y", spnPosY));
        grid.add(compactCoord("W", spnPosW));
        grid.add(compactCoord("H", spnPosH));

        JPanel posBtns = new JPanel(new GridLayout(1, 2, 6, 0));
        posBtns.setOpaque(false);
        posBtns.setAlignmentX(Component.LEFT_ALIGNMENT);
        posBtns.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        StudioButton btnApplyPos = new StudioButton("Apply", null, ButtonVariant.PRIMARY);
        btnApplyPos.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnApplyPos.setPreferredSize(new Dimension(0, 26));
        btnApplyPos.addActionListener(e -> applyExactTransform());
        StudioButton btnCenter = new StudioButton("Center", IconKind.ALIGN, ButtonVariant.SECONDARY);
        btnCenter.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnCenter.setPreferredSize(new Dimension(0, 26));
        btnCenter.addActionListener(e -> centerSelectedSticker());
        posBtns.add(btnApplyPos);
        posBtns.add(btnCenter);

        posBox.add(hdr);
        posBox.add(Box.createVerticalStrut(3));
        posBox.add(lblSelectedLayerInfo);
        posBox.add(Box.createVerticalStrut(8));
        posBox.add(grid);
        posBox.add(Box.createVerticalStrut(8));
        posBox.add(posBtns);

        // Middle: Layer Stack List
        JPanel stackWrap = new JPanel(new BorderLayout());
        stackWrap.setOpaque(false);
        JLabel sh = new JLabel("LAYER STACK (TOP → BOTTOM)");
        sh.setFont(StudioTheme.FONT_MICRO);
        sh.setForeground(StudioTheme.TEXT_MUTED);
        sh.setBorder(new EmptyBorder(10, 12, 6, 12));

        layersListPanel = new JPanel();
        layersListPanel.setLayout(new BoxLayout(layersListPanel, BoxLayout.Y_AXIS));
        layersListPanel.setOpaque(false);
        layersListPanel.setBorder(new EmptyBorder(2, 10, 10, 10));

        JScrollPane sp = new JScrollPane(layersListPanel);
        StudioTheme.styleScrollPane(sp);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        stackWrap.add(sh, BorderLayout.NORTH);
        stackWrap.add(sp, BorderLayout.CENTER);

        // Footer: Z-Order + Lock + Delete buttons
        JPanel foot = new JPanel(new GridLayout(1, 4, 4, 0));
        foot.setOpaque(false);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(8, 10, 10, 10)));
        StudioButton bFront = new StudioButton("Front", null, ButtonVariant.SECONDARY);
        bFront.setFont(StudioTheme.FONT_MICRO);
        bFront.setMargin(new Insets(0, 2, 0, 2));
        bFront.setToolTipText("Bring selected sticker forward one layer");
        bFront.addActionListener(e -> moveSelectedLayer(1));

        StudioButton bBack = new StudioButton("Back", null, ButtonVariant.SECONDARY);
        bBack.setFont(StudioTheme.FONT_MICRO);
        bBack.setMargin(new Insets(0, 2, 0, 2));
        bBack.setToolTipText("Send selected sticker back one layer");
        bBack.addActionListener(e -> moveSelectedLayer(-1));

        StudioButton bLock = new StudioButton("Lock", null, ButtonVariant.SECONDARY);
        bLock.setFont(StudioTheme.FONT_MICRO);
        bLock.setMargin(new Insets(0, 2, 0, 2));
        bLock.setToolTipText("Lock or unlock selected sticker against accidental dragging");
        bLock.addActionListener(e -> toggleLockSelectedSticker());

        StudioButton bDel = new StudioButton("Del", null, ButtonVariant.DANGER);
        bDel.setFont(StudioTheme.FONT_MICRO);
        bDel.setMargin(new Insets(0, 2, 0, 2));
        bDel.setToolTipText("Remove selected sticker (Delete)");
        bDel.addActionListener(e -> deleteSelectedSticker());

        foot.add(bFront);
        foot.add(bBack);
        foot.add(bLock);
        foot.add(bDel);

        wrap.add(posBox, BorderLayout.NORTH);
        wrap.add(stackWrap, BorderLayout.CENTER);
        wrap.add(foot, BorderLayout.SOUTH);
        return wrap;
    }

    private JPanel compactCoord(String lbl, JSpinner sp) {
        JPanel p = new JPanel(new BorderLayout(4, 0));
        p.setOpaque(false);
        JLabel l = new JLabel(lbl);
        l.setFont(StudioTheme.FONT_SMALL_BOLD);
        l.setForeground(StudioTheme.TEXT_MUTED);
        l.setPreferredSize(new Dimension(14, 24));
        p.add(l, BorderLayout.WEST);
        p.add(sp, BorderLayout.CENTER);
        return p;
    }

    private void syncPosInspector() {
        if (spnPosX == null || lblSelectedLayerInfo == null) return;
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            lblSelectedLayerInfo.setText("No sticker selected");
            return;
        }
        StickerEngine.Placement p = list.get(selectedStickerIdx);
        boolean locked = lockedStickerIndices.contains(selectedStickerIdx);
        lblSelectedLayerInfo.setText("Layer #" + (selectedStickerIdx + 1) + (locked ? "  [LOCKED]" : ""));
        syncingPosInspector = true;
        spnPosX.setValue(Math.round(StickerEngine.pxToMm(p.x, engine.dpi) * 10.0) / 10.0);
        spnPosY.setValue(Math.round(StickerEngine.pxToMm(p.y, engine.dpi) * 10.0) / 10.0);
        spnPosW.setValue(Math.round(StickerEngine.pxToMm(p.img.getWidth(), engine.dpi) * 10.0) / 10.0);
        spnPosH.setValue(Math.round(StickerEngine.pxToMm(p.img.getHeight(), engine.dpi) * 10.0) / 10.0);
        syncingPosInspector = false;
    }

    private void applyExactTransform() {
        if (syncingPosInspector) return;
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            setStatus("Select a sticker first to apply X / Y / W / H", StudioTheme.CYAN);
            return;
        }
        StickerEngine.Placement p = list.get(selectedStickerIdx);
        int nx = (int) Math.round(StickerEngine.mmToPx(((Number) spnPosX.getValue()).doubleValue(), engine.dpi));
        int ny = (int) Math.round(StickerEngine.mmToPx(((Number) spnPosY.getValue()).doubleValue(), engine.dpi));
        int nw = Math.max(24, (int) Math.round(StickerEngine.mmToPx(((Number) spnPosW.getValue()).doubleValue(), engine.dpi)));
        int nh = Math.max(24, (int) Math.round(StickerEngine.mmToPx(((Number) spnPosH.getValue()).doubleValue(), engine.dpi)));
        nw = Math.min(pageW, nw);
        nh = Math.min(pageH, nh);
        if (nw != p.img.getWidth() || nh != p.img.getHeight()) {
            double fx = (double) nw / Math.max(1, p.img.getWidth());
            double fy = (double) nh / Math.max(1, p.img.getHeight());
            BufferedImage scaled = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
            Graphics2D sg = scaled.createGraphics();
            sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            sg.drawImage(p.img, 0, 0, nw, nh, null);
            sg.dispose();
            List<List<Point2D.Double>> sp = new ArrayList<>(p.polys.size());
            for (List<Point2D.Double> poly : p.polys) {
                List<Point2D.Double> np = new ArrayList<>(poly.size());
                for (Point2D.Double pt : poly) np.add(new Point2D.Double(pt.x * fx, pt.y * fy));
                sp.add(np);
            }
            p.img = scaled;
            p.polys = sp;
        }
        p.x = Math.max(0, Math.min(pageW - p.img.getWidth(), nx));
        p.y = Math.max(0, Math.min(pageH - p.img.getHeight(), ny));
        rebuildCurrentSheet(list);
        refreshLayersPanel();
        markDirty();
        setStatus("Updated Layer #" + (selectedStickerIdx + 1) + " exact position & size", StudioTheme.SUCCESS);
    }

    private void centerSelectedSticker() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) return;
        StickerEngine.Placement p = list.get(selectedStickerIdx);
        p.x = Math.max(0, (pageW - p.img.getWidth()) / 2);
        p.y = Math.max(0, (pageH - p.img.getHeight()) / 2);
        rebuildCurrentSheet(list);
        refreshLayersPanel();
        markDirty();
        setStatus("Centered Layer #" + (selectedStickerIdx + 1) + " on sheet", StudioTheme.SUCCESS);
    }

    private void moveSelectedLayer(int delta) {
        List<StickerEngine.Placement> list = currentPagePlacements();
        int idx = selectedStickerIdx;
        int target = idx + delta;
        if (idx < 0 || idx >= list.size() || target < 0 || target >= list.size()) return;
        Collections.swap(list, idx, target);
        boolean lockA = lockedStickerIndices.contains(idx);
        boolean lockB = lockedStickerIndices.contains(target);
        if (lockA) lockedStickerIndices.add(target); else lockedStickerIndices.remove(target);
        if (lockB) lockedStickerIndices.add(idx); else lockedStickerIndices.remove(idx);
        selectedStickerIdx = target;
        rebuildCurrentSheet(list);
        refreshLayersPanel();
        markDirty();
        setStatus(delta > 0 ? "Brought layer forward" : "Sent layer backward", StudioTheme.CYAN);
    }

    private void toggleLockSelectedSticker() {
        if (selectedStickerIdx < 0) return;
        if (lockedStickerIndices.contains(selectedStickerIdx)) {
            lockedStickerIndices.remove(selectedStickerIdx);
            setStatus("Unlocked Layer #" + (selectedStickerIdx + 1), StudioTheme.CYAN);
        } else {
            lockedStickerIndices.add(selectedStickerIdx);
            setStatus("Locked Layer #" + (selectedStickerIdx + 1) + " (drag disabled)", StudioTheme.WARNING);
        }
        refreshLayersPanel();
    }

    private void refreshLayersPanel() {
        syncPosInspector();
        if (layersListPanel == null) return;
        layersListPanel.removeAll();
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (list.isEmpty()) {
            JLabel empty = new JLabel("No stickers on this page");
            empty.setFont(StudioTheme.FONT_SMALL);
            empty.setForeground(StudioTheme.TEXT_MUTED);
            empty.setBorder(new EmptyBorder(8, 4, 8, 4));
            layersListPanel.add(empty);
        } else {
            // Render top-to-bottom (last drawn = top layer)
            for (int i = list.size() - 1; i >= 0; i--) {
                final int idx = i;
                StickerEngine.Placement p = list.get(i);
                boolean sel = (idx == selectedStickerIdx);
                boolean locked = lockedStickerIndices.contains(idx);
                StudioCard row = new StudioCard(4);
                row.setLayout(new BorderLayout(8, 0));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
                row.setPreferredSize(new Dimension(0, 44));
                row.setBorder(new EmptyBorder(5, 8, 5, 8));
                row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                row.setCardColors(sel ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                        sel ? StudioTheme.ACCENT : StudioTheme.BORDER);
                row.add(buildThumbnail(p.img, 30), BorderLayout.WEST);

                JPanel txt = new JPanel(new GridLayout(2, 1, 0, 1));
                txt.setOpaque(false);
                JLabel nm = new JLabel("Sticker #" + (idx + 1) + (locked ? "  [LOCKED]" : ""));
                nm.setFont(StudioTheme.FONT_SMALL_BOLD);
                nm.setForeground(locked ? StudioTheme.WARNING : StudioTheme.TEXT_PRIMARY);
                String dims = String.format(Locale.US, "%.1f × %.1f mm  ·  (%.0f, %.0f)",
                        StickerEngine.pxToMm(p.img.getWidth(), engine.dpi),
                        StickerEngine.pxToMm(p.img.getHeight(), engine.dpi),
                        StickerEngine.pxToMm(p.x, engine.dpi),
                        StickerEngine.pxToMm(p.y, engine.dpi));
                JLabel dm = new JLabel(dims);
                dm.setFont(StudioTheme.FONT_MICRO);
                dm.setForeground(StudioTheme.TEXT_MUTED);
                txt.add(nm);
                txt.add(dm);
                row.add(txt, BorderLayout.CENTER);

                row.addMouseListener(new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent e) {
                        selectedStickerIdx = idx;
                        refreshLayersPanel();
                        canvasPanel.repaint();
                    }
                });
                layersListPanel.add(row);
                layersListPanel.add(Box.createVerticalStrut(4));
            }
        }
        layersListPanel.revalidate();
        layersListPanel.repaint();
    }

    private JScrollPane buildPropertiesTab() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(6, 6, 16, 6));

        // Section 1: Sheet & Page Layout (expanded)
        CollapsibleSection secSheet = new CollapsibleSection("Sheet & Page Layout", IconKind.LAYERS, true);
        JPanel sb = secSheet.getBody();
        // Quick Sheet Presets (built-in + saved user presets)
        File userPresetFile = new File(new File(System.getProperty("user.home"), ".sticker_studio_pro"), "presets.properties");
        List<SheetPreset> allPresets = new ArrayList<>(SheetPreset.builtInPresets());
        try {
            allPresets.addAll(SheetPreset.loadUserPresets(userPresetFile));
        } catch (Exception ignored) {
        }
        JComboBox<String> cmbSheetTemplate = StudioTheme.createComboBox(
                allPresets.stream().map(pr -> pr.name).toArray(String[]::new), "");
        cmbSheetTemplate.insertItemAt("— Apply Sheet Preset —", 0);
        cmbSheetTemplate.setSelectedIndex(0);
        cmbSheetTemplate.setToolTipText("Apply a complete print-shop preset (size, DPI, spacing, margin, offset, finish)");
        cmbSheetTemplate.addActionListener(e -> {
            int idx = cmbSheetTemplate.getSelectedIndex();
            if (idx <= 0 || idx - 1 >= allPresets.size())
                return;
            SheetPreset sp = allPresets.get(idx - 1);
            syncingCanvasSize = true;
            cmbDpi.setSelectedItem(sp.dpi + " DPI");
            cmbPreset.setSelectedItem(StickerEngine.PAGE_PRESETS.containsKey(sp.sheetSizeKey) ? sp.sheetSizeKey : "Custom");
            spnCustomW.setValue(sp.widthMm);
            spnCustomH.setValue(sp.heightMm);
            syncingCanvasSize = false;
            spnSpacing.setValue(sp.gapMm);
            spnMargin.setValue(sp.marginMm);
            spnOffset.setValue(sp.offsetMm);
            chkRegMarks.setSelected(sp.registrationMarks);
            if (cmbFinish != null) {
                cmbFinish.setSelectedItem(sp.vinylFinish);
            }
            manualPlacements.clear();
            updateSheetSpecBadge();
            runProcessing();
            setStatus("Applied preset: " + sp.name, StudioTheme.SUCCESS);
        });
        sb.add(StudioTheme.formRow("Sheet Preset", cmbSheetTemplate));
        sb.add(Box.createVerticalStrut(4));
        StudioButton btnSavePreset = new StudioButton("Save Current as Preset…", IconKind.SAVE, ButtonVariant.SECONDARY);
        btnSavePreset.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnSavePreset.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnSavePreset.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        btnSavePreset.addActionListener(e -> {
            String name = JOptionPane.showInputDialog(this, "Enter a name for this sheet preset:", "Save Sheet Preset",
                    JOptionPane.PLAIN_MESSAGE);
            if (name == null || name.isBlank())
                return;
            String trimmed = name.trim();
            int dpiVal = getSelectedDpi();
            SheetPreset custom = new SheetPreset(
                    trimmed,
                    String.valueOf(cmbPreset.getSelectedItem()),
                    ((Number) spnCustomW.getValue()).doubleValue(),
                    ((Number) spnCustomH.getValue()).doubleValue(),
                    dpiVal,
                    ((Number) spnSpacing.getValue()).doubleValue(),
                    ((Number) spnMargin.getValue()).doubleValue(),
                    ((Number) spnOffset.getValue()).doubleValue(),
                    finishMode != null ? finishMode : "Normal",
                    chkRegMarks.isSelected());
            try {
                List<SheetPreset> userList = new ArrayList<>(SheetPreset.loadUserPresets(userPresetFile));
                userList.removeIf(p0 -> p0.name.equalsIgnoreCase(trimmed));
                userList.add(custom);
                SheetPreset.saveUserPresets(userList, userPresetFile);
                allPresets.removeIf(p0 -> p0.name.equalsIgnoreCase(trimmed));
                allPresets.add(custom);
                cmbSheetTemplate.addItem(trimmed);
                cmbSheetTemplate.setSelectedItem(trimmed);
                setStatus("Saved preset: " + trimmed, StudioTheme.SUCCESS);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Failed to save preset:\n" + ex.getMessage(),
                        "Save Preset Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        sb.add(btnSavePreset);
        sb.add(Box.createVerticalStrut(6));
        chkSheetMode = addToggle(sb, "Pack onto print sheet", true);
        sb.add(Box.createVerticalStrut(6));
        cmbDpi = addCombo(sb, "Print DPI", new String[] { "300 DPI", "150 DPI", "600 DPI" }, "300 DPI");
        cmbDpi.addActionListener(e -> updateSheetSpecBadge());
        cmbPdfColor = addCombo(sb, "PDF Color", new String[] { "CMYK (Print Press)", "RGB (Screen / Inkjet)" }, "CMYK (Print Press)");
        cmbPdfColor.setToolTipText("CMYK embeds DeviceCMYK artwork + named CutContour spot color matching your RGB hues");
        cmbPreset = addCombo(sb, "Page Size",
                new String[] { "A4", "A3", "A3+", "Letter", "Tabloid", "12x12", "12x18", "13x19", "Custom" }, "A4");

        customSizeRows = new JPanel();
        customSizeRows.setLayout(new BoxLayout(customSizeRows, BoxLayout.Y_AXIS));
        customSizeRows.setOpaque(false);
        spnCustomW = addSpinner(customSizeRows, "Canvas Width (mm)", 210.0, 50.0, 2000.0, 1.0);
        spnCustomH = addSpinner(customSizeRows, "Canvas Height (mm)", 297.0, 50.0, 2000.0, 1.0);

        JPanel swapRow = new JPanel(new BorderLayout());
        swapRow.setOpaque(false);
        swapRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        swapRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        StudioButton btnInlineSwap = new StudioButton("Swap W / H", IconKind.FLIP_H, ButtonVariant.SECONDARY);
        btnInlineSwap.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnInlineSwap.setPreferredSize(new Dimension(0, 26));
        btnInlineSwap.setToolTipText("Swap Canvas Width and Height (Portrait ⇄ Landscape)");
        btnInlineSwap.addActionListener(e -> {
            double w = ((Number) spnCustomW.getValue()).doubleValue();
            double h = ((Number) spnCustomH.getValue()).doubleValue();
            syncingCanvasSize = true;
            spnCustomW.setValue(h);
            spnCustomH.setValue(w);
            cmbPreset.setSelectedItem("Custom");
            syncingCanvasSize = false;
            manualPlacements.clear();
            updateSheetSpecBadge();
            runProcessing();
        });
        swapRow.add(btnInlineSwap, BorderLayout.CENTER);
        customSizeRows.add(swapRow);
        customSizeRows.add(Box.createVerticalStrut(6));
        customSizeRows.setVisible(true);
        sb.add(customSizeRows);

        javax.swing.event.ChangeListener sizeEditListener = e -> {
            if (syncingCanvasSize)
                return;
            syncingCanvasSize = true;
            if (!"Custom".equals(cmbPreset.getSelectedItem())) {
                cmbPreset.setSelectedItem("Custom");
            }
            syncingCanvasSize = false;
            updateSheetSpecBadge();
        };
        spnCustomW.addChangeListener(sizeEditListener);
        spnCustomH.addChangeListener(sizeEditListener);

        cmbPreset.addActionListener(e -> {
            if (syncingCanvasSize)
                return;
            String pr = (String) cmbPreset.getSelectedItem();
            double[] dims = StickerEngine.PAGE_PRESETS.get(pr);
            if (dims != null) {
                syncingCanvasSize = true;
                spnCustomW.setValue(dims[0]);
                spnCustomH.setValue(dims[1]);
                syncingCanvasSize = false;
            }
            updateSheetSpecBadge();
            sb.revalidate();
        });

        spnSpacing = addSpinner(sb, "Sticker Spacing (mm)", 5.0, 1.0, 30.0, 0.5);
        spnMargin = addSpinner(sb, "Sheet Margin (mm)", 10.0, 2.0, 40.0, 1.0);
        sb.add(Box.createVerticalStrut(4));
        chkRegMarks = addToggle(sb, "Registration marks", true);
        chkAutoRotate = addToggle(sb, "Auto-rotate 90° to fit", true);
        chkFillSpace = addToggle(sb, "Auto-fill before export", true);
        chkMirrorPrint = addToggle(sb, "Mirror print (Sublimation)", false);
        chkMirrorPrint.setToolTipText("Horizontally mirror the full sheet & cutlines for heat-transfer / sublimation vinyl");

        // Section 2: Cutline Geometry (expanded)
        CollapsibleSection secCut = new CollapsibleSection("Cutline Geometry", IconKind.SCISSORS, true);
        JPanel cb = secCut.getBody();
        spnOffset = addSpinner(cb, "Cutline Offset (mm)", 2.0, 0.0, 15.0, 0.5);
        spnSmooth = addSpinner(cb, "Smoothing (mm)", 0.2, 0.05, 2.0, 0.05);
        spnBleed = addSpinner(cb, "Artwork Bleed (mm)", 0.0, 0.0, 5.0, 0.5);
        cmbJoin = addCombo(cb, "Corner Style", new String[] { "round", "mitre", "bevel" }, "round");
        cmbCutColor = StudioTheme.createComboBox(new String[] { "Magenta", "Red", "Blue", "Green", "Black" }, "Magenta");
        cmbCutColor.setPreferredSize(new Dimension(118, 27));
        cmbCutColor.addActionListener(e -> {
            String sel = String.valueOf(cmbCutColor.getSelectedItem());
            cutlinePreviewColor = switch (sel) {
                case "Red" -> new Color(220, 38, 38);
                case "Blue" -> new Color(38, 128, 235);
                case "Green" -> new Color(16, 185, 129);
                case "Black" -> Color.BLACK;
                default -> new Color(236, 72, 153);
            };
            canvasPanel.repaint();
        });
        cb.add(StudioTheme.formRow("Cutline Color", cmbCutColor));

        // Section 3: Boundary Detection (collapsed by default)
        CollapsibleSection secDet = new CollapsibleSection("Boundary Detection", IconKind.SLIDERS, false);
        JPanel db = secDet.getBody();
        cmbMode = addCombo(db, "Detection Mode", new String[] { "auto", "alpha", "white_bg" }, "auto");
        spnAlpha = addSpinner(db, "Alpha Threshold", 10.0, 0.0, 255.0, 5.0);
        spnBg = addSpinner(db, "Background Cutoff", 240.0, 100.0, 255.0, 2.0);
        spnMinArea = addSpinner(db, "Min Area (mm²)", 5.0, 0.5, 50.0, 0.5);
        db.add(Box.createVerticalStrut(4));
        chkFillHoles = addToggle(db, "Fill internal holes", true);

        p.add(secSheet);
        p.add(StudioTheme.hairline());
        p.add(secCut);
        p.add(StudioTheme.hairline());
        p.add(secDet);
        p.add(Box.createVerticalStrut(10));
        JPanel resetWrap = new JPanel(new BorderLayout());
        resetWrap.setOpaque(false);
        resetWrap.setBorder(new EmptyBorder(0, 8, 0, 8));
        resetWrap.setAlignmentX(Component.LEFT_ALIGNMENT);
        resetWrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        StudioButton btnResetDefaults = new StudioButton("Reset Layout Defaults", IconKind.UNDO, ButtonVariant.GHOST);
        btnResetDefaults.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnResetDefaults.addActionListener(e -> {
            syncingCanvasSize = true;
            cmbPreset.setSelectedItem("A4");
            spnCustomW.setValue(210.0);
            spnCustomH.setValue(297.0);
            cmbDpi.setSelectedItem("300 DPI");
            spnOffset.setValue(2.0);
            spnSmooth.setValue(0.2);
            spnBleed.setValue(0.0);
            cmbJoin.setSelectedItem("round");
            spnSpacing.setValue(5.0);
            spnMargin.setValue(10.0);
            chkRegMarks.setSelected(true);
            chkAutoRotate.setSelected(true);
            chkFillSpace.setSelected(true);
            cmbMode.setSelectedItem("auto");
            spnAlpha.setValue(10.0);
            spnBg.setValue(240.0);
            spnMinArea.setValue(5.0);
            chkFillHoles.setSelected(true);
            syncingCanvasSize = false;
            manualPlacements.clear();
            updateSheetSpecBadge();
            runProcessing();
            setStatus("Reset layout & cutline settings to defaults", StudioTheme.CYAN);
        });
        resetWrap.add(btnResetDefaults, BorderLayout.CENTER);
        p.add(resetWrap);
        p.add(Box.createVerticalGlue());

        JScrollPane sp = new JScrollPane(p);
        StudioTheme.styleScrollPane(sp);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        return sp;
    }

    private JPanel buildExportTab() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);

        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setOpaque(false);
        list.setBorder(new EmptyBorder(12, 12, 12, 12));

        JLabel sub = new JLabel("EXPORT PACKAGES");
        sub.setFont(StudioTheme.FONT_MICRO);
        sub.setForeground(StudioTheme.TEXT_MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        list.add(sub);
        list.add(Box.createVerticalStrut(8));

        list.add(exportCard("Print & Cut PDF", "Artwork + reg marks + cutlines (RGB/CMYK)", IconKind.FILE_PDF,
                new Color(239, 68, 68), true, e -> exportPdf("combined_pdf", "print_and_cut.pdf")));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("CMYK Press PDF", "DeviceCMYK + CutContour spot color", IconKind.FILE_PDF,
                new Color(219, 27, 136), true, e -> exportPdf("combined_pdf", "print_and_cut_cmyk.pdf", true)));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Cutlines-Only PDF", "Plotter-ready vector contour paths", IconKind.SCISSORS,
                new Color(236, 72, 153), true, e -> exportPdf("cutlines_pdf", "cutlines_only.pdf")));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Artwork-Only PDF", "Clean print sheet without cutlines", IconKind.FILE_PDF,
                new Color(16, 185, 129), true, e -> exportPdf("artwork_pdf", "artwork_only.pdf")));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Vector SVG", "Scalable cutter & web vector file", IconKind.FILE_SVG,
                StudioTheme.CYAN, true, e -> exportSvg()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("AutoCAD DXF", "Industrial CAD / plotter format", IconKind.FILE_DXF,
                StudioTheme.ACCENT_HOVER, true, e -> exportDxf()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Preview PNG", "Lossless proof image · Free in Trial", IconKind.FILE_IMG,
                new Color(167, 139, 250), false, e -> exportPng()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Print JPG", "Compact JPEG image · Free in Trial", IconKind.FILE_IMG,
                new Color(245, 158, 11), false, e -> exportRaster("jpg", "JPEG Image")));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Bitmap BMP", "Uncompressed BMP · Free in Trial", IconKind.FILE_IMG,
                new Color(148, 163, 184), false, e -> exportRaster("bmp", "BMP Image")));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Print Sheet (Ctrl+P)", "Send directly to your printer", IconKind.FILE_PDF,
                StudioTheme.ACCENT_HOVER, false, e -> printCurrentSheet()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("All Pages (PNG)", "Export every sheet page to folder", IconKind.LAYERS,
                new Color(45, 157, 120), false, e -> exportAllPagesPng()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Dual-Layer SVG", "Red KissCut + Blue DieCut layers", IconKind.FILE_SVG,
                StudioTheme.CYAN, true, e -> exportDualLayerSvgAction()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Client Proof PNG", "Watermarked SAMPLE proof image", IconKind.FILE_IMG,
                new Color(218, 123, 17), false, e -> exportWatermarkedProofAction()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Job Ticket Slip", "Printable order summary sheet", IconKind.FILE_PDF,
                StudioTheme.TEXT_SECONDARY, false, e -> exportJobSlipAction()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Save Project (.ssp)", "Encrypted editable workspace", IconKind.SAVE,
                StudioTheme.ACCENT_HOVER, false, e -> saveProjectAction()));
        list.add(Box.createVerticalStrut(7));
        list.add(exportCard("Open Project (.ssp)", "Restore saved .ssp workspace", IconKind.FOLDER,
                StudioTheme.TEXT_SECONDARY, false, e -> openProjectAction()));
        list.add(Box.createVerticalGlue());

        JScrollPane sp = new JScrollPane(list);
        StudioTheme.styleScrollPane(sp);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 12, 12, 12)));
        StudioButton zipBtn = new StudioButton("Export All (ZIP)", IconKind.DOWNLOAD, ButtonVariant.PRIMARY);
        zipBtn.setPreferredSize(new Dimension(0, 38));
        zipBtn.setToolTipText("Bundle all formats into one ZIP archive (Ctrl+E)");
        zipBtn.addActionListener(e -> exportZip());
        footer.add(zipBtn, BorderLayout.CENTER);

        wrap.add(sp, BorderLayout.CENTER);
        wrap.add(footer, BorderLayout.SOUTH);
        return wrap;
    }

    private JPanel exportCard(String title, String desc, IconKind icon, Color iconColor, boolean proOnly,
            ActionListener al) {
        StudioCard card = new StudioCard(9);
        card.setLayout(new BorderLayout(10, 0));
        card.setBorder(new EmptyBorder(10, 12, 10, 12));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JLabel ic = new JLabel(new VectorIcon(icon, 18, iconColor)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                g2.setColor(new Color(iconColor.getRed(), iconColor.getGreen(), iconColor.getBlue(), 28));
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 8, 8));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        ic.setPreferredSize(new Dimension(36, 36));
        ic.setHorizontalAlignment(SwingConstants.CENTER);

        JPanel txt = new JPanel(new GridLayout(2, 1, 0, 1));
        txt.setOpaque(false);
        JLabel t = new JLabel(title);
        t.setFont(StudioTheme.FONT_BODY_BOLD);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel d = new JLabel(desc);
        d.setFont(StudioTheme.FONT_SMALL);
        d.setForeground(StudioTheme.TEXT_MUTED);
        txt.add(t);
        txt.add(d);

        card.add(ic, BorderLayout.WEST);
        card.add(txt, BorderLayout.CENTER);

        if (proOnly) {
            StudioBadge badge = new StudioBadge("PRO", StudioTheme.WARNING_SOFT, new Color(252, 211, 77),
                    new Color(180, 115, 18));
            proBadges.add(badge);
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 8));
            right.setOpaque(false);
            right.add(badge);
            card.add(right, BorderLayout.EAST);
        }

        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                card.setCardColors(StudioTheme.BG_CARD_HOVER, StudioTheme.BORDER_STRONG);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                card.setCardColors(StudioTheme.BG_CARD, StudioTheme.BORDER);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                al.actionPerformed(new ActionEvent(card, ActionEvent.ACTION_PERFORMED, title));
            }
        });
        return card;
    }

    // ── Photos List Rendering ────────────────────────────────────────
    private void renderPhotosList() {
        photosContainer.removeAll();
        lblPhotoCount.setText(String.valueOf(loadedPhotos.size()));

        if (loadedPhotos.isEmpty()) {
            JPanel empty = new JPanel() {
                @Override
                protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    Graphics2D g2 = (Graphics2D) g.create();
                    StudioTheme.enableAA(g2);
                    g2.setColor(StudioTheme.BORDER_STRONG);
                    g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10f,
                            new float[] { 5f, 5f }, 0f));
                    g2.draw(new RoundRectangle2D.Float(1, 1, getWidth() - 2f, getHeight() - 2f, 10, 10));
                    g2.dispose();
                }
            };
            empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
            empty.setOpaque(false);
            empty.setBorder(new EmptyBorder(24, 16, 24, 16));
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            empty.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
            empty.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            empty.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    openFiles();
                }
            });

            JLabel ic = new JLabel(new VectorIcon(IconKind.UPLOAD, 24, StudioTheme.TEXT_MUTED));
            ic.setAlignmentX(Component.CENTER_ALIGNMENT);
            JLabel t = new JLabel("No images yet");
            t.setFont(StudioTheme.FONT_BODY_BOLD);
            t.setForeground(StudioTheme.TEXT_SECONDARY);
            t.setAlignmentX(Component.CENTER_ALIGNMENT);
            JLabel s = new JLabel("PNG · JPG · WEBP · BMP", SwingConstants.CENTER);
            s.setFont(StudioTheme.FONT_SMALL);
            s.setForeground(StudioTheme.TEXT_MUTED);
            s.setAlignmentX(Component.CENTER_ALIGNMENT);
            s.setMaximumSize(new Dimension(220, 18));

            empty.add(ic);
            empty.add(Box.createVerticalStrut(8));
            empty.add(t);
            empty.add(Box.createVerticalStrut(2));
            empty.add(s);
            photosContainer.add(empty);
        } else {
            for (int i = 0; i < loadedPhotos.size(); i++) {
                final int idx = i;
                PhotoItem it = loadedPhotos.get(i);

                StudioCard card = new StudioCard(9);
                card.setLayout(new BorderLayout(8, 6));
                card.setBorder(new EmptyBorder(8, 8, 8, 8));
                card.setAlignmentX(Component.LEFT_ALIGNMENT);
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 84));

                // Thumbnail with subtle checkerboard
                BufferedImage thumbSource = it.rotationDeg == 0 ? it.img : engine.rotateImage(it.img, it.rotationDeg);
                if (it.flipH || it.flipV)
                    thumbSource = engine.flipImage(thumbSource, it.flipH, it.flipV);
                JPanel thumbBox = buildThumbnail(thumbSource, 50);
                card.add(thumbBox, BorderLayout.WEST);

                JPanel info = new JPanel(new BorderLayout(0, 6));
                info.setOpaque(false);

                // Top row: file name + remove button
                JPanel top = new JPanel(new BorderLayout(4, 0));
                top.setOpaque(false);
                String displayName = it.name + (it.rotationDeg > 0 ? "  · " + it.rotationDeg + "°" : "");
                JLabel nameLbl = new JLabel(displayName);
                nameLbl.setFont(StudioTheme.FONT_SMALL_BOLD);
                nameLbl.setForeground(StudioTheme.TEXT_PRIMARY);
                nameLbl.setToolTipText(it.name);

                StudioButton delBtn = iconBtn(IconKind.CLOSE, "Remove photo");
                delBtn.setPreferredSize(new Dimension(22, 22));
                delBtn.addActionListener(e -> {
                    pushUndo();
                    loadedPhotos.remove(idx);
                    manualPlacements.clear();
                    if (loadedPhotos.isEmpty())
                        clearAllPhotos();
                    else {
                        renderPhotosList();
                        runProcessing();
                    }
                });
                JPanel topActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
                topActions.setOpaque(false);
                if (isEditableItem(it)) {
                    StudioButton editBtn = iconBtn(IconKind.SLIDERS, editLabelFor(it));
                    editBtn.setPreferredSize(new Dimension(22, 22));
                    editBtn.addActionListener(e -> editPhotoItem(idx));
                    topActions.add(editBtn);
                }
                topActions.add(delBtn);
                top.add(nameLbl, BorderLayout.CENTER);
                top.add(topActions, BorderLayout.EAST);

                // Bottom row: size dropdown + quick rotate/flip + copy stepper
                JPanel bot = new JPanel(new BorderLayout(4, 0));
                bot.setOpaque(false);

                JComboBox<String> szBox = StudioTheme.createComboBox(
                        new String[] { "30 mm", "50 mm", "75 mm", "100 mm", "Original", "Custom mm" }, it.sizeMode);
                szBox.setFont(StudioTheme.FONT_SMALL);
                szBox.setPreferredSize(new Dimension(86, 24));
                szBox.addActionListener(e -> {
                    String sel = (String) szBox.getSelectedItem();
                    it.sizeMode = sel;
                    if ("30 mm".equals(sel))
                        it.targetWMm = 30.0;
                    else if ("50 mm".equals(sel))
                        it.targetWMm = 50.0;
                    else if ("75 mm".equals(sel))
                        it.targetWMm = 75.0;
                    else if ("100 mm".equals(sel))
                        it.targetWMm = 100.0;
                    else if ("Custom mm".equals(sel)) {
                        String cur = it.targetWMm != null ? String.valueOf(it.targetWMm) : "50.0";
                        String ans = JOptionPane.showInputDialog(this, "Enter sticker width in mm:", cur);
                        if (ans != null && !ans.isBlank()) {
                            try {
                                double v = Double.parseDouble(ans.trim());
                                if (v > 0)
                                    it.targetWMm = v;
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    } else {
                        it.targetWMm = null;
                    }
                    manualPlacements.clear();
                    runProcessing();
                });

                JPanel miniActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
                miniActions.setOpaque(false);

                StudioButton rotBtn = iconBtn(IconKind.ROTATE, "Rotate 90° clockwise");
                rotBtn.setPreferredSize(new Dimension(24, 24));
                rotBtn.addActionListener(e -> {
                    it.rotationDeg = (it.rotationDeg + 90) % 360;
                    manualPlacements.clear();
                    renderPhotosList();
                    runProcessing();
                });

                StudioButton flipHBtn = new StudioButton("", IconKind.FLIP_H,
                        it.flipH ? ButtonVariant.ACCENT_SOFT : ButtonVariant.GHOST);
                flipHBtn.setToolTipText("Flip horizontally (this photo)");
                flipHBtn.setPreferredSize(new Dimension(22, 24));
                flipHBtn.setMargin(new Insets(0, 0, 0, 0));
                flipHBtn.addActionListener(e -> {
                    it.flipH = !it.flipH;
                    manualPlacements.clear();
                    renderPhotosList();
                    runProcessing();
                });

                StudioButton flipVBtn = new StudioButton("", IconKind.FLIP_V,
                        it.flipV ? ButtonVariant.ACCENT_SOFT : ButtonVariant.GHOST);
                flipVBtn.setToolTipText("Flip vertically (this photo)");
                flipVBtn.setPreferredSize(new Dimension(22, 24));
                flipVBtn.setMargin(new Insets(0, 0, 0, 0));
                flipVBtn.addActionListener(e -> {
                    it.flipV = !it.flipV;
                    manualPlacements.clear();
                    renderPhotosList();
                    runProcessing();
                });

                // Compact copy stepper
                StudioCard stepper = new StudioCard(4);
                stepper.setCardColors(StudioTheme.BG_INPUT, StudioTheme.BORDER);
                stepper.setLayout(new FlowLayout(FlowLayout.CENTER, 0, 0));
                StudioButton minus = iconBtn(IconKind.MINUS, "Decrease copies");
                minus.setPreferredSize(new Dimension(20, 22));
                JLabel cpLbl = new JLabel(String.valueOf(it.copies), SwingConstants.CENTER);
                cpLbl.setFont(StudioTheme.FONT_SMALL_BOLD);
                cpLbl.setForeground(StudioTheme.TEXT_PRIMARY);
                cpLbl.setPreferredSize(new Dimension(18, 22));
                StudioButton plus = iconBtn(IconKind.PLUS, "Increase copies");
                plus.setPreferredSize(new Dimension(20, 22));
                minus.addActionListener(e -> {
                    if (it.copies > 1) {
                        it.copies--;
                        manualPlacements.clear();
                        renderPhotosList();
                        runProcessing();
                    }
                });
                plus.addActionListener(e -> {
                    it.copies++;
                    manualPlacements.clear();
                    renderPhotosList();
                    runProcessing();
                });
                stepper.add(minus);
                stepper.add(cpLbl);
                stepper.add(plus);

                miniActions.add(rotBtn);
                miniActions.add(flipHBtn);
                miniActions.add(flipVBtn);
                miniActions.add(Box.createHorizontalStrut(2));
                miniActions.add(stepper);

                bot.add(szBox, BorderLayout.WEST);
                bot.add(miniActions, BorderLayout.EAST);

                info.add(top, BorderLayout.NORTH);
                info.add(bot, BorderLayout.SOUTH);
                card.add(info, BorderLayout.CENTER);
                card.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        if (e.getClickCount() == 2 && isEditableItem(it)) {
                            editPhotoItem(idx);
                        }
                    }

                    @Override
                    public void mousePressed(MouseEvent e) {
                        if (SwingUtilities.isRightMouseButton(e))
                            showPhotoContextMenu(card, e.getX(), e.getY(), idx);
                    }
                });

                photosContainer.add(card);
                photosContainer.add(Box.createVerticalStrut(6));
            }
        }
        photosContainer.revalidate();
        photosContainer.repaint();
    }

    private JPanel buildThumbnail(BufferedImage src, int size) {
        return new JPanel() {
            {
                setPreferredSize(new Dimension(size, size));
                setOpaque(false);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                RoundRectangle2D clip = new RoundRectangle2D.Float(0, 0, size, size, 7, 7);
                g2.setClip(clip);
                // Checkerboard for alpha transparency
                int cs = 6;
                for (int y = 0; y < size; y += cs) {
                    for (int x = 0; x < size; x += cs) {
                        g2.setColor(((x / cs + y / cs) % 2 == 0) ? new Color(56, 56, 56) : new Color(40, 40, 40));
                        g2.fillRect(x, y, cs, cs);
                    }
                }
                if (src != null) {
                    double scale = Math.min((double) (size - 6) / src.getWidth(),
                            (double) (size - 6) / src.getHeight());
                    int dw = Math.max(1, (int) Math.round(src.getWidth() * scale));
                    int dh = Math.max(1, (int) Math.round(src.getHeight() * scale));
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g2.drawImage(src, (size - dw) / 2, (size - dh) / 2, dw, dh, null);
                }
                g2.setClip(null);
                g2.setColor(StudioTheme.BORDER);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, size - 1f, size - 1f, 7, 7));
                g2.dispose();
            }
        };
    }

    // ── Status Helpers ───────────────────────────────────────────────
    private void setStatus(String text, Color dotColor) {
        lblStatus.setText(text);
        lblStatusDot.setForeground(dotColor);
    }

    private void updateSheetSpecBadge() {
        String preset = (String) cmbPreset.getSelectedItem();
        String dpiStr = (String) cmbDpi.getSelectedItem();
        String dims = currentCanvasDimsMmText();
        lblSheetSpec.setText(
                (preset != null ? preset : "A4") + " · " + dims + " mm · " + (dpiStr != null ? dpiStr : "300 DPI"));
        if (btnCanvasSize != null) {
            btnCanvasSize.setText((preset != null ? preset : "A4") + " · " + dims);
        }
    }

    private double[] currentCanvasSizeMm() {
        String preset = (String) cmbPreset.getSelectedItem();
        if ("Custom".equals(preset)) {
            return new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                    ((Number) spnCustomH.getValue()).doubleValue() };
        }
        double[] d = StickerEngine.PAGE_PRESETS.get(preset);
        return d != null ? new double[] { d[0], d[1] } : new double[] { 210.0, 297.0 };
    }

    private String currentCanvasDimsMmText() {
        double[] wh = currentCanvasSizeMm();
        return String.format(Locale.US, "%.0f×%.0f", wh[0], wh[1]);
    }

    /**
     * Full dark modal editor for canvas/sheet size, custom mm dimensions,
     * orientation swap, and DPI.
     */
    private void openCanvasSizeDialog() {
        JDialog dlg = new JDialog(this, "Edit Canvas Size", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 14));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(18, 22, 18, 22));

        JPanel head = new JPanel(new GridLayout(2, 1, 0, 2));
        head.setOpaque(false);
        JLabel hdr = new JLabel("Edit Canvas Size");
        hdr.setFont(StudioTheme.FONT_TITLE);
        hdr.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel sub = new JLabel("Choose a paper preset, enter custom mm dimensions, or swap Portrait / Landscape.");
        sub.setFont(StudioTheme.FONT_SMALL);
        sub.setForeground(StudioTheme.TEXT_SECONDARY);
        head.add(hdr);
        head.add(sub);

        String[] selectedPreset = { (String) cmbPreset.getSelectedItem() };
        double[] curWH = currentCanvasSizeMm();
        JSpinner dlgW = StudioTheme.createSpinner(curWH[0], 50.0, 2000.0, 1.0);
        JSpinner dlgH = StudioTheme.createSpinner(curWH[1], 50.0, 2000.0, 1.0);
        dlgW.setPreferredSize(new Dimension(108, 30));
        dlgH.setPreferredSize(new Dimension(108, 30));
        JComboBox<String> dlgDpi = StudioTheme.createComboBox(
                new String[] { "150 DPI", "300 DPI", "600 DPI" }, (String) cmbDpi.getSelectedItem());
        dlgDpi.setPreferredSize(new Dimension(112, 30));

        // Preset Grid
        JPanel grid = new JPanel(new GridLayout(2, 4, 8, 8));
        grid.setOpaque(false);
        Map<String, StudioCard> cards = new LinkedHashMap<>();
        Runnable refreshCards = () -> cards.forEach((pr, card) -> {
            boolean active = pr.equals(selectedPreset[0]);
            card.setCardColors(active ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                    active ? StudioTheme.ACCENT : StudioTheme.BORDER);
        });
        for (Map.Entry<String, String> entry : PAPER_DIMS.entrySet()) {
            String pr = entry.getKey();
            StudioCard c = new StudioCard(8);
            c.setLayout(new GridLayout(2, 1, 0, 2));
            c.setBorder(new EmptyBorder(10, 10, 10, 10));
            c.setPreferredSize(new Dimension(114, 54));
            c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JLabel n = new JLabel(pr, SwingConstants.CENTER);
            n.setFont(StudioTheme.FONT_BODY_BOLD);
            n.setForeground(StudioTheme.TEXT_PRIMARY);
            JLabel dm = new JLabel(entry.getValue(), SwingConstants.CENTER);
            dm.setFont(StudioTheme.FONT_MICRO);
            dm.setForeground(StudioTheme.TEXT_MUTED);
            c.add(n);
            c.add(dm);
            c.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    selectedPreset[0] = pr;
                    double[] pwh = StickerEngine.PAGE_PRESETS.get(pr);
                    if (pwh != null) {
                        dlgW.setValue(pwh[0]);
                        dlgH.setValue(pwh[1]);
                    }
                    refreshCards.run();
                }
            });
            cards.put(pr, c);
            grid.add(c);
        }
        refreshCards.run();

        // Manual W / H + Swap + DPI bar
        StudioCard customCard = new StudioCard(9);
        customCard.setCardColors(StudioTheme.BG_INPUT, StudioTheme.BORDER);
        customCard.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 10));
        JLabel lw = new JLabel("Width (mm)");
        lw.setFont(StudioTheme.FONT_SMALL_BOLD);
        lw.setForeground(StudioTheme.TEXT_SECONDARY);
        JLabel lh = new JLabel("Height (mm)");
        lh.setFont(StudioTheme.FONT_SMALL_BOLD);
        lh.setForeground(StudioTheme.TEXT_SECONDARY);
        StudioButton btnSwap = new StudioButton("Swap W / H", IconKind.FLIP_H, ButtonVariant.SECONDARY);
        btnSwap.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnSwap.setToolTipText("Switch between Portrait and Landscape orientation");
        btnSwap.addActionListener(e -> {
            double w = ((Number) dlgW.getValue()).doubleValue();
            double h = ((Number) dlgH.getValue()).doubleValue();
            dlgW.setValue(h);
            dlgH.setValue(w);
            selectedPreset[0] = "Custom";
            refreshCards.run();
        });
        dlgW.addChangeListener(e -> {
            selectedPreset[0] = "Custom";
            refreshCards.run();
        });
        dlgH.addChangeListener(e -> {
            selectedPreset[0] = "Custom";
            refreshCards.run();
        });

        customCard.add(lw);
        customCard.add(dlgW);
        customCard.add(lh);
        customCard.add(dlgH);
        customCard.add(btnSwap);
        customCard.add(dlgDpi);

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.add(grid, BorderLayout.CENTER);
        center.add(customCard, BorderLayout.SOUTH);

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bot.setOpaque(false);
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.GHOST);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton apply = new StudioButton("Apply Canvas Size", IconKind.LAYERS, ButtonVariant.PRIMARY);
        apply.addActionListener(e -> {
            double nw = ((Number) dlgW.getValue()).doubleValue();
            double nh = ((Number) dlgH.getValue()).doubleValue();
            syncingCanvasSize = true;
            spnCustomW.setValue(nw);
            spnCustomH.setValue(nh);
            cmbDpi.setSelectedItem(dlgDpi.getSelectedItem());
            cmbPreset.setSelectedItem("Custom".equals(selectedPreset[0]) ? "Custom" : selectedPreset[0]);
            syncingCanvasSize = false;
            customSizeRows.setVisible(true);
            manualPlacements.clear();
            updateSheetSpecBadge();
            runProcessing();
            setStatus("Canvas updated: " + currentCanvasDimsMmText() + " mm · " + cmbDpi.getSelectedItem(),
                    StudioTheme.SUCCESS);
            dlg.dispose();
        });
        bot.add(cancel);
        bot.add(apply);

        dlg.add(head, BorderLayout.NORTH);
        dlg.add(center, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private void updateUsageBadge() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (list.isEmpty() || pageW <= 0 || pageH <= 0) {
            lblUsageBadge.setText("—");
            return;
        }
        double totalArea = (double) pageW * pageH;
        double used = 0;
        for (StickerEngine.Placement p : list) {
            used += (double) p.img.getWidth() * p.img.getHeight();
        }
        int pct = Math.min(100, (int) Math.round((used / totalArea) * 100.0));
        lblUsageBadge.setText("Used " + pct + "% · " + list.size() + " pcs");
    }

    private void pushUndo() {
        List<PhotoItem> snap = new ArrayList<>();
        for (PhotoItem it : loadedPhotos)
            snap.add(it.copy());
        undoStack.push(snap);
        if (undoStack.size() > 15)
            undoStack.removeLast();
        redoStack.clear();
        updateUndoButtons();
    }

    private void performUndo() {
        if (undoStack.isEmpty())
            return;
        List<PhotoItem> cur = new ArrayList<>();
        for (PhotoItem it : loadedPhotos)
            cur.add(it.copy());
        redoStack.push(cur);
        loadedPhotos.clear();
        loadedPhotos.addAll(undoStack.pop());
        manualPlacements.clear();
        updateUndoButtons();
        if (loadedPhotos.isEmpty()) {
            clearAllPhotosNoUndo();
        } else {
            renderPhotosList();
            runProcessing();
            setStatus("Undo applied", StudioTheme.CYAN);
        }
    }

    private void performRedo() {
        if (redoStack.isEmpty())
            return;
        List<PhotoItem> cur = new ArrayList<>();
        for (PhotoItem it : loadedPhotos)
            cur.add(it.copy());
        undoStack.push(cur);
        loadedPhotos.clear();
        loadedPhotos.addAll(redoStack.pop());
        manualPlacements.clear();
        updateUndoButtons();
        if (loadedPhotos.isEmpty()) {
            clearAllPhotosNoUndo();
        } else {
            renderPhotosList();
            runProcessing();
            setStatus("Redo applied", StudioTheme.CYAN);
        }
    }

    private void updateUndoButtons() {
        if (btnUndo != null)
            btnUndo.setEnabled(!undoStack.isEmpty());
        if (btnRedo != null)
            btnRedo.setEnabled(!redoStack.isEmpty());
    }

    private void showPhotoContextMenu(Component comp, int x, int y, int idx) {
        if (idx < 0 || idx >= loadedPhotos.size())
            return;
        PhotoItem it = loadedPhotos.get(idx);
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(StudioTheme.BG_CARD);
        menu.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1));
        JMenuItem dup = new JMenuItem("Duplicate Photo", new VectorIcon(IconKind.COPY, 14, StudioTheme.TEXT_PRIMARY));
        dup.setFont(StudioTheme.FONT_SMALL_BOLD);
        dup.setForeground(StudioTheme.TEXT_PRIMARY);
        dup.setBackground(StudioTheme.BG_CARD);
        dup.setBorder(new EmptyBorder(6, 10, 6, 14));
        dup.addActionListener(e -> {
            pushUndo();
            PhotoItem c = it.copy();
            c.name = it.name + " (copy)";
            loadedPhotos.add(idx + 1, c);
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Duplicated " + it.name, StudioTheme.SUCCESS);
        });
        JMenuItem rst = new JMenuItem("Restore Original", new VectorIcon(IconKind.UNDO, 14, StudioTheme.TEXT_PRIMARY));
        rst.setFont(StudioTheme.FONT_SMALL_BOLD);
        rst.setForeground(StudioTheme.TEXT_PRIMARY);
        rst.setBackground(StudioTheme.BG_CARD);
        rst.setBorder(new EmptyBorder(6, 10, 6, 14));
        rst.setEnabled(
                it.originalImg != null && (it.img != it.originalImg || it.flipH || it.flipV || it.rotationDeg != 0));
        rst.addActionListener(e -> {
            pushUndo();
            it.img = it.originalImg;
            it.rotationDeg = 0;
            it.flipH = false;
            it.flipV = false;
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Restored original: " + it.name, StudioTheme.SUCCESS);
        });
        JMenuItem rm = new JMenuItem("Remove Photo", new VectorIcon(IconKind.TRASH, 14, StudioTheme.DANGER));
        rm.setFont(StudioTheme.FONT_SMALL_BOLD);
        rm.setForeground(StudioTheme.DANGER);
        rm.setBackground(StudioTheme.BG_CARD);
        rm.setBorder(new EmptyBorder(6, 10, 6, 14));
        rm.addActionListener(e -> {
            pushUndo();
            loadedPhotos.remove(idx);
            manualPlacements.clear();
            if (loadedPhotos.isEmpty())
                clearAllPhotosNoUndo();
            else {
                renderPhotosList();
                runProcessing();
            }
        });
        if (isEditableItem(it)) {
            JMenuItem editItem = new JMenuItem(editLabelFor(it), new VectorIcon(IconKind.SLIDERS, 14, StudioTheme.ACCENT_HOVER));
            editItem.setFont(StudioTheme.FONT_SMALL_BOLD);
            editItem.setForeground(StudioTheme.ACCENT_HOVER);
            editItem.setBackground(StudioTheme.BG_CARD);
            editItem.setBorder(new EmptyBorder(6, 10, 6, 14));
            editItem.addActionListener(e -> editPhotoItem(idx));
            menu.add(editItem);
            menu.addSeparator();
        }
        menu.add(dup);
        menu.add(rst);
        menu.addSeparator();
        menu.add(rm);
        menu.show(comp, x, y);
    }

    // ── Choose Paper Size Modal (Dark Studio) ────────────────────────
    private boolean askPaperSizeBeforeAdd() {
        final boolean[] ok = { false };
        JDialog dlg = new JDialog(this, "Choose Paper Size", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 14));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(20, 22, 18, 22));

        JPanel head = new JPanel(new GridLayout(2, 1, 0, 3));
        head.setOpaque(false);
        JLabel hdr = new JLabel("Choose Sheet Size");
        hdr.setForeground(StudioTheme.TEXT_PRIMARY);
        hdr.setFont(StudioTheme.FONT_TITLE);
        JLabel sub = new JLabel("Select the paper size for your print-and-cut layout.");
        sub.setForeground(StudioTheme.TEXT_SECONDARY);
        sub.setFont(StudioTheme.FONT_SMALL);
        head.add(hdr);
        head.add(sub);
        dlg.add(head, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(3, 3, 10, 10));
        grid.setOpaque(false);
        String cur = (String) cmbPreset.getSelectedItem();
        for (Map.Entry<String, String> entry : PAPER_DIMS.entrySet()) {
            String pr = entry.getKey();
            String dims = entry.getValue();
            boolean active = pr.equals(cur);
            StudioCard c = new StudioCard(9);
            c.setCardColors(active ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                    active ? StudioTheme.ACCENT : StudioTheme.BORDER);
            c.setLayout(new GridLayout(2, 1, 0, 2));
            c.setBorder(new EmptyBorder(12, 14, 12, 14));
            c.setPreferredSize(new Dimension(132, 62));
            c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JLabel n = new JLabel(pr, SwingConstants.CENTER);
            n.setFont(StudioTheme.FONT_BODY_BOLD);
            n.setForeground(active ? StudioTheme.ACCENT_HOVER : StudioTheme.TEXT_PRIMARY);
            JLabel dm = new JLabel(dims, SwingConstants.CENTER);
            dm.setFont(StudioTheme.FONT_SMALL);
            dm.setForeground(StudioTheme.TEXT_MUTED);
            c.add(n);
            c.add(dm);
            c.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    c.setCardColors(StudioTheme.BG_CARD_HOVER, StudioTheme.ACCENT);
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    c.setCardColors(active ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                            active ? StudioTheme.ACCENT : StudioTheme.BORDER);
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    cmbPreset.setSelectedItem(pr);
                    ok[0] = true;
                    dlg.dispose();
                }
            });
            grid.add(c);
        }

        StudioCard cust = new StudioCard(9);
        boolean isCust = "Custom".equals(cur);
        cust.setCardColors(isCust ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_INPUT,
                isCust ? StudioTheme.ACCENT : StudioTheme.BORDER_STRONG);
        cust.setLayout(new GridLayout(2, 1, 0, 2));
        cust.setBorder(new EmptyBorder(12, 14, 12, 14));
        cust.setPreferredSize(new Dimension(132, 62));
        cust.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JLabel cn = new JLabel("Custom…", SwingConstants.CENTER);
        cn.setFont(StudioTheme.FONT_BODY_BOLD);
        cn.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel cd = new JLabel("Any width × height", SwingConstants.CENTER);
        cd.setFont(StudioTheme.FONT_SMALL);
        cd.setForeground(StudioTheme.TEXT_MUTED);
        cust.add(cn);
        cust.add(cd);
        cust.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                String wStr = JOptionPane.showInputDialog(dlg, "Custom Width (mm):", spnCustomW.getValue());
                if (wStr == null)
                    return;
                String hStr = JOptionPane.showInputDialog(dlg, "Custom Height (mm):", spnCustomH.getValue());
                if (hStr == null)
                    return;
                try {
                    spnCustomW.setValue(Double.parseDouble(wStr.trim()));
                    spnCustomH.setValue(Double.parseDouble(hStr.trim()));
                    cmbPreset.setSelectedItem("Custom");
                    ok[0] = true;
                    dlg.dispose();
                } catch (NumberFormatException ignored) {
                }
            }
        });
        grid.add(cust);
        dlg.add(grid, BorderLayout.CENTER);

        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.GHOST);
        cancel.addActionListener(e -> dlg.dispose());
        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bot.setOpaque(false);
        bot.add(cancel);
        dlg.add(bot, BorderLayout.SOUTH);

        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
        return ok[0];
    }

    // ── File Loading & Processing ────────────────────────────────────
    private void openFiles() {
        File[] chosen = StudioImagePicker.showOpenDialog(this, "Select Sticker Images");
        if (chosen != null && chosen.length > 0) {
            addFiles(chosen);
        }
    }

    public void addFiles(File[] files) {
        if (files != null && files.length > 0 && !loadedPhotos.isEmpty())
            pushUndo();
        int added = 0;
        for (File f : files) {
            try {
                SecurityGuard.validateImageFile(f);
                BufferedImage img = engine.loadImage(f);
                PhotoItem item = new PhotoItem();
                item.name = f.getName();
                item.originalImg = img;
                item.img = img;
                loadedPhotos.add(item);
                added++;
            } catch (SecurityException sec) {
                setStatus("Blocked unsafe file: " + f.getName(), StudioTheme.DANGER);
                JOptionPane.showMessageDialog(this, sec.getMessage(), "Security Guard Blocked File",
                        JOptionPane.WARNING_MESSAGE);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Failed to load " + f.getName() + ": " + ex.getMessage());
            }
        }
        if (added > 0) {
            markDirty();
            manualPlacements.clear();
            // Immediately render a clean white sheet placeholder so the user sees the sheet
            // right away
            if (chkSheetMode.isSelected() && previewImg == null) {
                double[] wh = currentCanvasSizeMm();
                int sw = Math.max(200, (int) Math.round(wh[0] * 3.0));
                int sh = Math.max(200, (int) Math.round(wh[1] * 3.0));
                BufferedImage blank = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
                Graphics2D bg = blank.createGraphics();
                bg.setColor(Color.WHITE);
                bg.fillRect(0, 0, sw, sh);
                bg.dispose();
                previewImg = blank;
                zoomFit();
            }
            renderPhotosList();
            runProcessing();
        }
    }

    public void clearAllPhotos() {
        if (!loadedPhotos.isEmpty())
            pushUndo();
        clearAllPhotosNoUndo();
    }

    private void clearAllPhotosNoUndo() {
        processGen.incrementAndGet();
        if (progressBar != null)
            progressBar.setVisible(false);
        loadedPhotos.clear();
        multiPages.clear();
        currentPageIdx = 0;
        manualPlacements.clear();
        sheetImg = null;
        previewImg = null;
        sheetPolys.clear();
        selectedStickerIdx = -1;
        renderPhotosList();
        updatePageNav();
        updateUsageBadge();
        setStatus("Ready — Add photos to begin", StudioTheme.SUCCESS);
        canvasPanel.repaint();
    }

    public void runProcessing() {
        if (loadedPhotos.isEmpty())
            return;
        final int gen = processGen.incrementAndGet();
        final String dpiStr = (String) cmbDpi.getSelectedItem();
        final int dpi = dpiStr != null && dpiStr.contains("600") ? 600
                : (dpiStr != null && dpiStr.contains("150") ? 150 : 300);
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
                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                        ((Number) spnCustomH.getValue()).doubleValue() }
                : null;
        final double spacing = ((Number) spnSpacing.getValue()).doubleValue();
        final double margin = ((Number) spnMargin.getValue()).doubleValue();
        final boolean regMarks = chkRegMarks.isSelected();
        final boolean autoRotate = chkAutoRotate.isSelected();
        final String curPlacementMode = placementMode;
        final List<PhotoItem> snapshot = new ArrayList<>(loadedPhotos);

        setStatus("Processing cutlines & layout…", StudioTheme.WARNING);
        if (progressBar != null)
            progressBar.setVisible(true);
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
                    List<Integer> itemMap = new ArrayList<>();
                    for (int phIdx = 0; phIdx < snapshot.size(); phIdx++) {
                        PhotoItem phItem = snapshot.get(phIdx);
                        BufferedImage srcImg = phItem.rotationDeg == 0 ? phItem.img
                                : engine.rotateImage(phItem.img, phItem.rotationDeg);
                        if (phItem.flipH || phItem.flipV)
                            srcImg = engine.flipImage(srcImg, phItem.flipH, phItem.flipV);
                        BufferedImage trimmed = engine.trimTransparentMargins(srcImg, alpha);
                        BufferedImage resized = engine.resizeArtwork(trimmed, phItem.targetWMm, null, 100.0);
                        boolean[][] mask = engine.extractArtworkMask(resized, alpha, bg, fill, mode, 0, 3);
                        if (bleed > 0)
                            resized = engine.generateArtworkBleed(resized, mask, bleed);
                        List<List<Point2D.Double>> contours = engine.findContours(mask, minArea);
                        List<List<Point2D.Double>> polys = engine.generateOffsetPolygons(contours, offset, smooth,
                                join);
                        StickerEngine.Item tpl = new StickerEngine.Item(resized, polys);
                        uniqueTemplates.add(tpl);
                        for (int c = 0; c < phItem.copies; c++) {
                            items.add(tpl);
                            itemMap.add(phIdx);
                        }
                    }
                    lastTemplates = uniqueTemplates;
                    lastItemToPhotoIdx = itemMap;
                    if (items.isEmpty())
                        return null;

                    if ("Manual (Drag)".equals(curPlacementMode) && sheetMode) {
                        if (manualPlacements.size() == items.size()) {
                            placements = new ArrayList<>();
                            for (int i = 0; i < items.size(); i++) {
                                placements.add(new StickerEngine.Placement(items.get(i).img, items.get(i).polys,
                                        manualPlacements.get(i).x, manualPlacements.get(i).y, i));
                            }
                        } else {
                            placements = engine.computeAutoPlacements(items, preset, custom, spacing, margin,
                                    autoRotate);
                        }
                        StickerEngine.SheetPage page = engine.composeManualSheet(placements, preset, custom, margin,
                                regMarks);
                        pages = new ArrayList<>(Collections.singletonList(page));
                        sImg = page.sheetImg;
                        sPolys = page.sheetPolys;
                        pw = page.widthPx;
                        ph = page.heightPx;
                        statusText = String.format(Locale.US, "%d cutline(s)  ·  %.1f×%.1f mm  ·  Manual (%d)",
                                sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi),
                                placements.size());
                    } else if (sheetMode) {
                        pages = engine.buildMultiGraphicSheets(items, preset, custom, spacing, margin, regMarks,
                                autoRotate);
                        StickerEngine.SheetPage p1 = pages.get(0);
                        sImg = p1.sheetImg;
                        sPolys = p1.sheetPolys;
                        pw = p1.widthPx;
                        ph = p1.heightPx;
                        int totalPlaced = pages.stream().mapToInt(p -> p.placedCount).sum();
                        statusText = String.format(Locale.US,
                                "%d cutline(s)  ·  %.1f×%.1f mm  ·  %d sticker(s) on %d page(s)",
                                sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi),
                                totalPlaced, pages.size());
                    } else {
                        sImg = items.get(0).img;
                        sPolys = items.get(0).polys;
                        pw = sImg.getWidth();
                        ph = sImg.getHeight();
                        pages = new ArrayList<>(
                                Collections.singletonList(new StickerEngine.SheetPage(sImg, sPolys, pw, ph, 1)));
                        statusText = String.format(Locale.US, "%d cutline(s)  ·  Artwork %.1f×%.1f mm",
                                sPolys.size(), StickerEngine.pxToMm(pw, dpi), StickerEngine.pxToMm(ph, dpi));
                    }
                    if (chkMirrorPrint != null && chkMirrorPrint.isSelected()) {
                        sImg = engine.flipImage(sImg, true, false);
                        sPolys = engine.flipPolys(sPolys, pw, ph, true, false);
                        statusText += "  ·  MIRROR";
                    }
                    pImg = engine.renderPreview(sImg, sPolys);
                } catch (Throwable t) {
                    err = t;
                }
                return null;
            }

            @Override
            protected void done() {
                if (gen != processGen.get())
                    return;
                if (progressBar != null)
                    progressBar.setVisible(false);
                if (err != null) {
                    String msg = (err instanceof OutOfMemoryError)
                            ? "Image too large for available memory — lower DPI or resize photo."
                            : ("Error: "
                                    + (err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName()));
                    setStatus(msg, StudioTheme.DANGER);
                    return;
                }
                if (pImg == null)
                    return;
                multiPages = pages;
                currentPageIdx = 0;
                if (placements != null)
                    manualPlacements = placements;
                sheetImg = sImg;
                sheetPolys = sPolys;
                pageW = pw;
                pageH = ph;
                previewImg = pImg;
                if (sheetPolys.isEmpty()) {
                    setStatus(
                            "0 cutlines detected — try switching Detection Mode to white_bg or lowering Alpha Threshold",
                            StudioTheme.WARNING);
                } else {
                    setStatus(statusText, StudioTheme.SUCCESS);
                }
                updatePageNav();
                updateUsageBadge();
                zoomFit();
            }
        }.execute();
    }

    private void setZoomCentered(double newScale) {
        canvasScale = Math.max(0.05, Math.min(8.0, newScale));
        panX = 0;
        panY = 0;
        updateZoomLabel();
        canvasPanel.repaint();
    }

    private void showZoomMenu(Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(StudioTheme.BG_CARD);
        menu.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1));
        for (int pct : new int[] { 25, 50, 75, 100, 150, 200, 400 }) {
            JMenuItem mi = simpleToolItem(pct + "%", IconKind.ZOOM_IN, e -> setZoomCentered(pct / 100.0));
            menu.add(mi);
        }
        menu.addSeparator();
        menu.add(simpleToolItem("Fit Sheet (Ctrl+0)", IconKind.FIT, e -> zoomFit()));
        menu.add(simpleToolItem("Actual 100% (Ctrl+1)", IconKind.FIT, e -> setZoomCentered(1.0)));
        menu.add(simpleToolItem("Reset Pan / Center", IconKind.ALIGN, e -> { panX = 0; panY = 0; canvasPanel.repaint(); }));
        menu.show(anchor, 0, anchor.getHeight() + 2);
    }

    private void zoomFit() {
        if (previewImg == null) {
            canvasPanel.repaint();
            return;
        }
        int cw = Math.max(120, canvasPanel.getWidth() - 64);
        int ch = Math.max(120, canvasPanel.getHeight() - 64);
        canvasScale = Math.min((double) cw / previewImg.getWidth(), (double) ch / previewImg.getHeight());
        panX = 0;
        panY = 0;
        updateZoomLabel();
        canvasPanel.repaint();
    }

    private List<StickerEngine.Placement> currentPagePlacements() {
        if ("Manual (Drag)".equals(placementMode) && !manualPlacements.isEmpty()) {
            return manualPlacements;
        }
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            return multiPages.get(currentPageIdx).placements;
        }
        return Collections.emptyList();
    }

    private void fillCurrentPageSpace() {
        if (multiPages == null || multiPages.isEmpty() || lastTemplates.isEmpty()) {
            setStatus("Add and process photos first", StudioTheme.CYAN);
            return;
        }
        if (currentPageIdx < 0 || currentPageIdx >= multiPages.size())
            return;
        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                        ((Number) spnCustomH.getValue()).doubleValue() }
                : null;
        StickerEngine.SheetPage cur = multiPages.get(currentPageIdx);
        int before = cur.placedCount;
        StickerEngine.SheetPage filled = engine.fillRemainingSpace(
                cur, lastTemplates, preset, custom,
                ((Number) spnSpacing.getValue()).doubleValue(),
                ((Number) spnMargin.getValue()).doubleValue(),
                chkRegMarks.isSelected(), chkAutoRotate.isSelected());
        multiPages.set(currentPageIdx, filled);
        sheetImg = filled.sheetImg;
        sheetPolys = filled.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        int added = filled.placedCount - before;
        if (added > 0) {
            setStatus("Added " + added + " sticker(s) to fill empty space (" + filled.placedCount + " total)",
                    StudioTheme.SUCCESS);
        } else {
            setStatus("Sheet is already full — no more stickers fit on page " + (currentPageIdx + 1), StudioTheme.CYAN);
        }
        canvasPanel.repaint();
    }

    private void autoAlignCurrentPage() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (list.isEmpty()) {
            setStatus("Add photos in Sheet Mode first", StudioTheme.CYAN);
            return;
        }
        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                        ((Number) spnCustomH.getValue()).doubleValue() }
                : null;
        double spacingVal = ((Number) spnSpacing.getValue()).doubleValue();
        int marginPx = (int) StickerEngine.mmToPx(((Number) spnMargin.getValue()).doubleValue(), engine.dpi)
                + engine.safeBorderGapPx(spacingVal);
        engine.alignPlacementsForCutting(list, pageW, pageH, marginPx);
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        setStatus("Auto-aligned all cutlines symmetrically for cutting", StudioTheme.SUCCESS);
        canvasPanel.repaint();
    }

    private void rotateSelectedSticker() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            setStatus("Click a sticker on the sheet first, then press R to rotate", StudioTheme.CYAN);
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
                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                        ((Number) spnCustomH.getValue()).doubleValue() }
                : null;
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        setStatus("Rotated sticker #" + (selectedStickerIdx + 1) + " by 90°", StudioTheme.SUCCESS);
        canvasPanel.repaint();
    }

    private void flipSelectedSticker(boolean horizontal, boolean vertical) {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            setStatus("Click a sticker on the sheet first, then press F / V to flip", StudioTheme.CYAN);
            return;
        }
        StickerEngine.Placement p = list.get(selectedStickerIdx);
        int w = p.img.getWidth(), h = p.img.getHeight();
        p.img = engine.flipImage(p.img, horizontal, vertical);
        p.polys = engine.flipPolys(p.polys, w, h, horizontal, vertical);

        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                        ((Number) spnCustomH.getValue()).doubleValue() }
                : null;
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        setStatus("Flipped sticker #" + (selectedStickerIdx + 1) + (horizontal ? " horizontally" : " vertically"),
                StudioTheme.SUCCESS);
        canvasPanel.repaint();
    }

    private void duplicateSelectedSticker() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size()) {
            setStatus("Click a sticker on the sheet first, then press Ctrl+D to duplicate", StudioTheme.CYAN);
            return;
        }
        StickerEngine.Placement src = list.get(selectedStickerIdx);
        int nx = Math.min(Math.max(0, pageW - src.img.getWidth()), src.x + 36);
        int ny = Math.min(Math.max(0, pageH - src.img.getHeight()), src.y + 36);
        StickerEngine.Placement clone = new StickerEngine.Placement(src.img, src.polys, nx, ny, src.sourceIdx);
        list.add(clone);
        selectedStickerIdx = list.size() - 1;
        rebuildCurrentSheet(list);
        setStatus("Duplicated sticker — drag or align to position", StudioTheme.SUCCESS);
    }

    private void deleteSelectedSticker() {
        List<StickerEngine.Placement> list = currentPagePlacements();
        if (selectedStickerIdx < 0 || selectedStickerIdx >= list.size())
            return;
        list.remove(selectedStickerIdx);
        selectedStickerIdx = -1;
        rebuildCurrentSheet(list);
        setStatus("Removed sticker from sheet", StudioTheme.CYAN);
    }

    private void rebuildCurrentSheet(List<StickerEngine.Placement> list) {
        String preset = (String) cmbPreset.getSelectedItem();
        double[] custom = "Custom".equals(preset)
                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                        ((Number) spnCustomH.getValue()).doubleValue() }
                : null;
        StickerEngine.SheetPage updated = engine.composeManualSheet(list, preset, custom,
                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
        if (multiPages != null && currentPageIdx >= 0 && currentPageIdx < multiPages.size()) {
            multiPages.set(currentPageIdx, updated);
        }
        sheetImg = updated.sheetImg;
        sheetPolys = updated.sheetPolys;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        updateUsageBadge();
        refreshLayersPanel();
        canvasPanel.repaint();
    }

    private void updateZoomLabel() {
        lblZoom.setText(Math.round(canvasScale * 100) + "%");
    }

    // ── Pro Features & Dialogs ───────────────────────────────────────
    private boolean requireProFeature(String featureName) {
        if (licenseManager.isLicensed())
            return true;
        int opt = JOptionPane.showConfirmDialog(this,
                featureName + " is a Pro feature.\n\nActivate a Pro License key now?",
                "Pro License Required", JOptionPane.YES_NO_OPTION);
        if (opt == JOptionPane.YES_OPTION)
            openLicenseDialog();
        return licenseManager.isLicensed();
    }

    // ── In-App Keyboard Shortcuts Cheat Sheet (F1) ──────────────────
    private void openShortcutsCheatSheet() {
        JDialog dlg = new JDialog(this, "Keyboard Shortcuts (F1)", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 12));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(18, 22, 16, 22));

        JLabel hdr = new JLabel("Keyboard Shortcuts");
        hdr.setFont(StudioTheme.FONT_TITLE);
        hdr.setForeground(StudioTheme.TEXT_PRIMARY);

        StudioCard card = new StudioCard(5);
        String[][] rows = {
                { "Ctrl + O", "Open Images (Dark Studio Picker)" },
                { "Ctrl + V", "Paste Image or URL / Pinterest Link" },
                { "Ctrl + S", "Quick Save Snapshot (asks file name)" },
                { "Ctrl + Shift + S", "Save As / Choose Format (PDF, SVG, DXF…)" },
                { "Ctrl + Shift + A", "Toggle Auto-Save & Recovery" },
                { "Ctrl + P", "Print Sheet Directly" },
                { "Ctrl + E", "Export All Formats (ZIP)" },
                { "Ctrl + Z / Y", "Undo / Redo" },
                { "Ctrl + D / Delete", "Duplicate / Remove Selected Sticker" },
                { "R / F / V", "Rotate 90° / Flip H / Flip V" },
                { "Ctrl + + / - / 0", "Zoom In / Zoom Out / Fit Sheet" },
                { "Ctrl + 1 / 2", "Zoom 100% / Zoom 200%" },
                { "F1", "Show This Shortcuts Cheat Sheet" }
        };
        card.setLayout(new GridLayout(rows.length, 2, 16, 7));
        card.setBorder(new EmptyBorder(12, 16, 12, 16));
        for (String[] r : rows) {
            JLabel k = new JLabel(r[0]);
            k.setFont(StudioTheme.FONT_SMALL_BOLD);
            k.setForeground(StudioTheme.ACCENT_HOVER);
            JLabel v = new JLabel(r[1]);
            v.setFont(StudioTheme.FONT_SMALL);
            v.setForeground(StudioTheme.TEXT_PRIMARY);
            card.add(k);
            card.add(v);
        }

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bot.setOpaque(false);
        StudioButton close = new StudioButton("Close", null, ButtonVariant.PRIMARY);
        close.addActionListener(e -> dlg.dispose());
        bot.add(close);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(card, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.getRootPane().registerKeyboardAction(e -> dlg.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dlg.setVisible(true);
    }

    // ── What's New Dialog ────────────────────────────────────────────
    private void openWhatsNewDialog() {
        JDialog dlg = new JDialog(this, "What's New in Sticker Studio Pro v" + APP_VERSION, true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(640, 540);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 20, 14, 20)));
        JLabel title = new JLabel("What's New in Sticker Studio Pro v" + APP_VERSION);
        title.setFont(StudioTheme.FONT_TITLE);
        title.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel sub = new JLabel("Highlights of the latest production upgrades");
        sub.setFont(StudioTheme.FONT_SMALL);
        sub.setForeground(StudioTheme.TEXT_SECONDARY);
        JPanel ht = new JPanel(new GridLayout(2, 1, 0, 2));
        ht.setOpaque(false);
        ht.add(title);
        ht.add(sub);
        hdr.add(ht, BorderLayout.WEST);

        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setOpaque(false);
        list.setBorder(new EmptyBorder(14, 18, 14, 18));

        String[][] sections = {
                { "UI & PRECISION CANVAS",
                        "• Neutral graphite pro theme with flat 4 px geometry and crisp vector icons\n"
                        + "• Dark Image Picker with virtual-thread thumbnails, search, and filters\n"
                        + "• Live millimeter rulers, dashed print-safe margin guide & vinyl finish preview\n"
                        + "• Zoom-to-cursor wheel, preset menu (25%–400%), and Ctrl+0/1/2/+/- shortcuts\n"
                        + "• Inline Canvas Width/Height (mm) + Swap W / H inside the Inspector\n"
                        + "• Drag-to-resize corner handles & smart snap-to-guide lines" },
                { "CREATIVE & DESIGN TOOLS",
                        "• Background Remover Studio & Enhancer/FX Studio with 720 px bicubic preview\n"
                        + "• Multi-line Text Stickers with Gradient Fill & all system fonts\n"
                        + "• Live Font Auto-Loader: detects newly installed Windows fonts automatically\n"
                        + "• Arrow-key & mouse-wheel scrolling with instant live font preview\n"
                        + "• Reusable 24-color palette + editable #HEX code picker\n"
                        + "• Real scannable QR Code Generator, Code 39 Barcode, Curved Text & Shapes\n"
                        + "• Templates Library & Batch Name / CSV Label Generator" },
                { "SAVE, WORKFLOW & EXPORTS",
                        "• Undo / Redo (Ctrl+Z / Ctrl+Y), Duplicate (Ctrl+D), Flip H/V, Delete (Del)\n"
                        + "• Save As format picker (.PDF, .SVG, .DXF, .PNG, .JPG, .BMP, .ZIP)\n"
                        + "• Dual-layer KissCut (red) + DieCut (blue) SVG & Watermarked Client Proof\n"
                        + "• Auto-Save with encrypted crash recovery banner & Save Before Closing dialog\n"
                        + "• Direct Print (Ctrl+P), All Pages PNG export & printable Job Ticket Slip\n"
                        + "• Sheet Cost & Profit Calculator" },
                { "SECURITY & LICENSING",
                        "• AES-256-GCM + PBKDF2 (100k iter) encryption for licenses, prefs & .ssp projects\n"
                        + "• Magic-byte image validation & decompression-bomb dimension limits\n"
                        + "• Unique machine-bound license keys + SHA-256 JAR integrity check\n"
                        + "• Ed25519 asymmetric signature helpers ready for commercial licensing" }
        };

        for (String[] sec : sections) {
            StudioCard card = new StudioCard(5);
            card.setLayout(new BorderLayout(0, 6));
            card.setBorder(new EmptyBorder(10, 14, 10, 14));
            card.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel h = new JLabel(sec[0]);
            h.setFont(StudioTheme.FONT_MICRO);
            h.setForeground(StudioTheme.ACCENT_HOVER);
            JTextArea body = new JTextArea(sec[1]);
            body.setEditable(false);
            body.setOpaque(false);
            body.setForeground(StudioTheme.TEXT_SECONDARY);
            body.setFont(StudioTheme.FONT_SMALL);
            body.setLineWrap(true);
            body.setWrapStyleWord(true);
            card.add(h, BorderLayout.NORTH);
            card.add(body, BorderLayout.CENTER);
            list.add(card);
            list.add(Box.createVerticalStrut(8));
        }

        JScrollPane sp = new JScrollPane(list);
        StudioTheme.styleScrollPane(sp);

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        StudioButton close = new StudioButton("Got It", null, ButtonVariant.PRIMARY);
        close.addActionListener(e -> dlg.dispose());
        foot.add(close);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(sp, BorderLayout.CENTER);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── More Tools Menu & Extras Actions ─────────────────────────────
    private void showMoreToolsMenu(Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(StudioTheme.BG_CARD);
        menu.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1));
        menu.add(simpleToolItem("QR Code Sticker (Scannable)…", IconKind.FILE_IMG, e -> openQrStickerDialog()));
        menu.add(simpleToolItem("Import from URL / Pinterest…", IconKind.UPLOAD, e -> openUrlImportDialog()));
        menu.add(simpleToolItem("Paste Image / Link (Ctrl+V)", IconKind.COPY, e -> pasteFromClipboardAction()));
        menu.add(simpleToolItem("Barcode Sticker (Code 39)…", IconKind.FILE_IMG, e -> openBarcodeDialog()));
        menu.add(simpleToolItem("Templates Library…", IconKind.LAYERS, e -> openTemplatesDialog()));
        menu.add(simpleToolItem("Curved / Circle Text Label…", IconKind.ROTATE, e -> openCurvedTextDialog()));
        menu.add(simpleToolItem("Batch Name Labels (CSV / List)…", IconKind.LAYERS, e -> openBatchLabelsDialog()));
        menu.addSeparator();
        menu.add(simpleToolItem("Save Project (.ssp Encrypted)…", IconKind.SAVE, e -> saveProjectAction()));
        menu.add(simpleToolItem("Open Project (.ssp)…", IconKind.FOLDER, e -> openProjectAction()));
        menu.addSeparator();
        menu.add(simpleToolItem("Dual-Layer SVG (KissCut + DieCut)", IconKind.FILE_SVG, e -> exportDualLayerSvgAction()));
        menu.add(simpleToolItem("Preflight Check (Print & Cut)…", IconKind.INFO, e -> openPreflightDialog()));
        menu.add(simpleToolItem("Watermarked Client Proof PNG", IconKind.FILE_IMG, e -> exportWatermarkedProofAction()));
        menu.add(simpleToolItem("Printable Job Ticket Slip", IconKind.FILE_PDF, e -> exportJobSlipAction()));
        menu.addSeparator();
        menu.add(simpleToolItem("Sheet Cost & Profit Calculator", IconKind.SLIDERS, e -> openCostCalculator()));
        menu.addSeparator();
        menu.add(simpleToolItem("Keyboard Shortcuts (F1)", IconKind.INFO, e -> openShortcutsCheatSheet()));
        menu.add(simpleToolItem("Check for Updates…", IconKind.DOWNLOAD, e -> startBackgroundUpdateCheck(true)));
        menu.add(simpleToolItem("What's New in v2.0…", IconKind.SPARKLE, e -> openWhatsNewDialog()));
        menu.show(anchor, 0, anchor.getHeight() + 2);
    }

    private JMenuItem simpleToolItem(String text, IconKind icon, ActionListener al) {
        JMenuItem mi = new JMenuItem(text, new VectorIcon(icon, 14, StudioTheme.TEXT_PRIMARY));
        mi.setFont(StudioTheme.FONT_SMALL_BOLD);
        mi.setForeground(StudioTheme.TEXT_PRIMARY);
        mi.setBackground(StudioTheme.BG_CARD);
        mi.setBorder(new EmptyBorder(6, 12, 6, 16));
        mi.addActionListener(al);
        return mi;
    }

    private int getSelectedDpi() {
        String raw = cmbDpi != null ? String.valueOf(cmbDpi.getSelectedItem()) : "300";
        String digits = raw.replaceAll("[^0-9]", "");
        try {
            return digits.isEmpty() ? 300 : Integer.parseInt(digits);
        } catch (NumberFormatException ex) {
            return 300;
        }
    }

    private void openPreflightDialog() {
        int dpi = getSelectedDpi();
        double safeMarginMm = spnMargin != null ? ((Number) spnMargin.getValue()).doubleValue() : 5.0;
        PreflightChecker.Report report = PreflightChecker.checkSheets(multiPages, dpi, Math.max(0.0, safeMarginMm - 1.0));

        JDialog dlg = new JDialog(this, "Preflight Check — Print & Cut", true);
        dlg.setSize(520, 380);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);

        JPanel hdr = new JPanel(new BorderLayout(10, 0));
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(new EmptyBorder(12, 16, 12, 16));
        String badgeText = report.hasErrors() ? "ERRORS FOUND" : (report.warnCount > 0 ? "WARNINGS" : "READY TO PRINT");
        Color badgeColor = report.hasErrors() ? StudioTheme.DANGER : (report.warnCount > 0 ? new Color(217, 155, 46) : new Color(46, 169, 127));
        JLabel title = new JLabel("Print & Cut Preflight Report (" + dpi + " DPI)");
        title.setFont(StudioTheme.FONT_BODY_BOLD);
        title.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel statusBadge = new JLabel("  " + badgeText + "  ");
        statusBadge.setFont(StudioTheme.FONT_SMALL_BOLD);
        statusBadge.setOpaque(true);
        statusBadge.setBackground(badgeColor);
        statusBadge.setForeground(Color.WHITE);
        hdr.add(title, BorderLayout.WEST);
        hdr.add(statusBadge, BorderLayout.EAST);

        JTextArea area = new JTextArea(report.formatSummary());
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        area.setBackground(StudioTheme.BG_CANVAS);
        area.setForeground(StudioTheme.TEXT_PRIMARY);
        area.setBorder(new EmptyBorder(12, 14, 12, 14));
        JScrollPane sp = new JScrollPane(area);
        sp.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, StudioTheme.BORDER));

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        StudioButton btnClose = new StudioButton("Close", null, ButtonVariant.PRIMARY);
        btnClose.addActionListener(e -> dlg.dispose());
        foot.add(btnClose);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(sp, BorderLayout.CENTER);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── Import Image from URL / Pinterest / Clipboard (Ctrl+V) ──────
    private void openUrlImportDialog() {
        String prefill = WebImageImporter.readClipboardUrl();
        String url = JOptionPane.showInputDialog(
                this,
                "Paste a direct image URL or public Pinterest link (pinterest.com/pin/… or pin.it/…):",
                "Import from URL / Pinterest",
                JOptionPane.PLAIN_MESSAGE);
        if (url == null || url.isBlank()) {
            if (prefill == null) return;
            url = prefill;
        }
        importImageFromUrlAsync(url.trim());
    }

    private void pasteFromClipboardAction() {
        BufferedImage clipImg = WebImageImporter.readClipboardImage();
        if (clipImg != null) {
            addGeneratedPhoto("pasted_image.png", clipImg);
            setStatus("Pasted image from clipboard onto sheet", StudioTheme.SUCCESS);
            return;
        }
        String clipUrl = WebImageImporter.readClipboardUrl();
        if (clipUrl != null) {
            importImageFromUrlAsync(clipUrl);
            return;
        }
        setStatus("Clipboard has no image or URL (copy an image in Google Photos / Pinterest first)", StudioTheme.CYAN);
    }

    private void importImageFromUrlAsync(String url) {
        setStatus(WebImageImporter.isPinterestUrl(url) ? "Fetching image from Pinterest…" : "Downloading image from URL…",
                StudioTheme.CYAN);
        Thread t = new Thread(() -> {
            WebImageImporter.ImportedImage res = null;
            try {
                res = WebImageImporter.downloadFromUrl(url);
                BufferedImage img = engine.loadImage(res.tempFile);
                if (img == null) throw new IOException("Downloaded file is not a readable image.");
                String name = res.suggestedName;
                SwingUtilities.invokeLater(() -> {
                    addGeneratedPhoto(name, img);
                    setStatus("Imported " + name + " from web", StudioTheme.SUCCESS);
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    setStatus("Import failed: " + ex.getMessage(), StudioTheme.DANGER);
                    JOptionPane.showMessageDialog(this, "Could not import image:\n" + ex.getMessage(),
                            "URL / Pinterest Import Error", JOptionPane.ERROR_MESSAGE);
                });
            } finally {
                if (res != null && res.tempFile != null) {
                    res.tempFile.delete();
                }
            }
        }, "ssp-web-import");
        t.setDaemon(true);
        t.start();
    }

    private void addGeneratedPhoto(String name, BufferedImage img) {
        pushUndo();
        PhotoItem it = new PhotoItem();
        it.name = name;
        it.originalImg = img;
        it.img = img;
        loadedPhotos.add(it);
        markDirty();
        manualPlacements.clear();
        renderPhotosList();
        runProcessing();
    }

    private void commitGeneratedPhoto(PhotoItem editing, String name, BufferedImage img,
                                      java.util.function.Consumer<PhotoItem> specAssigner, String verb) {
        pushUndo();
        if (editing != null) {
            editing.name = name;
            editing.originalImg = img;
            editing.img = img;
            specAssigner.accept(editing);
            markDirty();
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Updated " + verb + ": " + editing.name, StudioTheme.SUCCESS);
        } else {
            PhotoItem item = new PhotoItem();
            item.name = name;
            item.originalImg = img;
            item.img = img;
            specAssigner.accept(item);
            loadedPhotos.add(item);
            markDirty();
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Added " + verb + ": " + item.name, StudioTheme.SUCCESS);
        }
    }

    // ── #1 True Scannable QR Code Sticker Tool ───────────────────────
    private void openQrStickerDialog() {
        openQrStickerDialog(null);
    }

    private void openQrStickerDialog(PhotoItem editing) {
        boolean isEdit = editing != null && editing.qrSpec != null;
        QrSpec initQr = isEdit ? editing.qrSpec : null;
        JDialog dlg = new JDialog(this, isEdit ? "Edit QR Code Sticker" : "QR Code Sticker Generator", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(760, 520);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel t = new JLabel(isEdit ? "Edit QR Code Sticker" : "QR Code Sticker (Scannable)");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        hdr.add(t, BorderLayout.WEST);

        String[] qrTypes = { "Auto-Detect", "Image Link (Opens Photo)", "Website URL", "Phone Call (tel:)", "SMS / Text", "WhatsApp", "Email (mailto:)", "Wi-Fi", "Plain Text" };
        JComboBox<String> cmbType = StudioTheme.createComboBox(qrTypes, initQr != null && initQr.qrType != null ? initQr.qrType : "Auto-Detect");
        JTextField tfUrl = new JTextField(initQr != null && initQr.value != null ? initQr.value : "+9779800000000");
        tfUrl.setBackground(StudioTheme.BG_INPUT);
        tfUrl.setForeground(StudioTheme.TEXT_PRIMARY);
        tfUrl.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfUrl.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));
        JTextField tfCap = new JTextField(initQr != null && initQr.caption != null ? initQr.caption : "SCAN TO CALL");
        tfCap.setBackground(StudioTheme.BG_INPUT);
        tfCap.setForeground(StudioTheme.TEXT_PRIMARY);
        tfCap.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfCap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));
        JLabel lblEncoded = new JLabel("Payload: tel:+9779800000000");
        lblEncoded.setFont(StudioTheme.FONT_MICRO);
        lblEncoded.setForeground(StudioTheme.ACCENT_HOVER);
        lblEncoded.setAlignmentX(Component.LEFT_ALIGNMENT);

        java.util.function.Supplier<String> buildPayload = () -> {
            String raw = tfUrl.getText() == null ? "" : tfUrl.getText().trim();
            String type = String.valueOf(cmbType.getSelectedItem());
            if (raw.isEmpty()) return "https://example.com";
            return switch (type) {
                case "Phone Call (tel:)" -> "tel:" + raw.replaceAll("[^+0-9]", "");
                case "SMS / Text" -> "smsto:" + raw.replaceAll("[^+0-9]", "");
                case "WhatsApp" -> "https://wa.me/" + raw.replaceAll("[^0-9]", "");
                case "Email (mailto:)" -> raw.toLowerCase(Locale.US).startsWith("mailto:") ? raw : "mailto:" + raw;
                case "Image Link (Opens Photo)", "Website URL" -> (raw.startsWith("http://") || raw.startsWith("https://")) ? raw : "https://" + raw;
                case "Wi-Fi" -> {
                    // Format input as SSID,PASSWORD
                    String[] sp = raw.split(",", 2);
                    String ssid = sp[0].trim();
                    String pass = sp.length > 1 ? sp[1].trim() : "";
                    yield "WIFI:T:" + (pass.isEmpty() ? "nopass" : "WPA") + ";S:" + ssid + ";P:" + pass + ";;";
                }
                case "Plain Text" -> raw;
                default -> {
                    // Auto-Detect
                    String lower = raw.toLowerCase(Locale.US);
                    if (lower.startsWith("http://") || lower.startsWith("https://")
                            || lower.startsWith("tel:") || lower.startsWith("mailto:")
                            || lower.startsWith("smsto:") || lower.startsWith("wifi:")) {
                        yield raw;
                    }
                    String digitsOnly = raw.replaceAll("[\\s\\-()]", "");
                    if (digitsOnly.matches("\\+?[0-9]{7,15}")) {
                        yield "tel:" + digitsOnly;
                    }
                    if (raw.contains("@") && raw.contains(".")) {
                        yield "mailto:" + raw;
                    }
                    if (raw.matches("(?i)[a-z0-9.-]+\\.[a-z]{2,}(/.*)?")) {
                        yield "https://" + raw;
                    }
                    yield raw;
                }
            };
        };

        final BufferedImage[] qrLogo = { initQr != null ? initQr.centerLogo : null };
        final File[] qrLogoFile = { (initQr != null && initQr.logoPath != null) ? new File(initQr.logoPath) : null };
        if (qrLogoFile[0] != null && !qrLogoFile[0].isFile()) qrLogoFile[0] = null;
        JLabel lblQrLogo = new JLabel(initQr != null && initQr.logoLabel != null ? initQr.logoLabel : "No center image selected");
        lblQrLogo.setFont(StudioTheme.FONT_MICRO);
        lblQrLogo.setForeground(qrLogo[0] != null ? StudioTheme.SUCCESS : StudioTheme.TEXT_MUTED);
        lblQrLogo.setAlignmentX(Component.LEFT_ALIGNMENT);

        ColorPickerField pickFg = new ColorPickerField(initQr != null && initQr.fgColor != null ? initQr.fgColor : Color.BLACK);
        ColorPickerField pickBg = new ColorPickerField(initQr != null && initQr.bgColor != null ? initQr.bgColor : Color.WHITE);

        JPanel previewBox = createPreviewBox("QR CODE PREVIEW (MAX 62 CHARS)", () ->
                QrGenerator.renderQrSticker(buildPayload.get(), tfCap.getText(), pickFg.getColor(), pickBg.getColor(), 380, qrLogo[0]));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(296, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 14, 14, 14)));
        JLabel l1 = new JLabel("Value (number, email, URL, or SSID,PASS):");
        l1.setFont(StudioTheme.FONT_SMALL_BOLD); l1.setForeground(StudioTheme.TEXT_SECONDARY);
        l1.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfUrl.setAlignmentX(Component.LEFT_ALIGNMENT); tfUrl.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel l2 = new JLabel("Caption (optional):");
        l2.setFont(StudioTheme.FONT_SMALL_BOLD); l2.setForeground(StudioTheme.TEXT_SECONDARY);
        l2.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfCap.setAlignmentX(Component.LEFT_ALIGNMENT); tfCap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        controls.add(StudioTheme.formRow("QR Action", cmbType));
        controls.add(Box.createVerticalStrut(10));
        controls.add(l1); controls.add(Box.createVerticalStrut(4)); controls.add(tfUrl);
        controls.add(Box.createVerticalStrut(4)); controls.add(lblEncoded);
        controls.add(Box.createVerticalStrut(10));
        JPanel logoRow = new JPanel(new GridLayout(1, 2, 6, 0));
        logoRow.setOpaque(false);
        logoRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        logoRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        StudioButton btnQrImg = new StudioButton("Add Image…", IconKind.FILE_IMG, ButtonVariant.PRIMARY);
        btnQrImg.setFont(StudioTheme.FONT_SMALL_BOLD);
        StudioButton btnQrImgClear = new StudioButton("Remove", IconKind.TRASH, ButtonVariant.SECONDARY);
        btnQrImgClear.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnQrImgClear.setEnabled(qrLogo[0] != null);
        logoRow.add(btnQrImg);
        logoRow.add(btnQrImgClear);

        StudioButton btnWifiShare = new StudioButton("Host on Wi-Fi", IconKind.LAYERS, ButtonVariant.SECONDARY);
        btnWifiShare.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnWifiShare.setToolTipText("Host this image on your local Wi-Fi so phones on the same Wi-Fi open it when scanned");
        btnWifiShare.setEnabled(qrLogoFile[0] != null);

        StudioButton btnUploadOnline = new StudioButton("Upload Online", IconKind.UPLOAD, ButtonVariant.SECONDARY);
        btnUploadOnline.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnUploadOnline.setToolTipText("Upload image online for a permanent public link that works anywhere");
        btnUploadOnline.setEnabled(qrLogoFile[0] != null);

        JPanel shareRow = new JPanel(new GridLayout(1, 2, 6, 0));
        shareRow.setOpaque(false);
        shareRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        shareRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        shareRow.add(btnWifiShare);
        shareRow.add(btnUploadOnline);

        btnQrImg.addActionListener(e -> {
            File[] picked = StudioImagePicker.showOpenDialog(StickerStudioApp.this, "Select Center Image / Logo for QR");
            if (picked == null || picked.length == 0) return;
            try {
                SecurityGuard.validateImageFile(picked[0]);
                BufferedImage img = engine.loadImage(picked[0]);
                if (img == null) throw new Exception("Unsupported image format.");
                qrLogo[0] = img;
                qrLogoFile[0] = picked[0];
                lblQrLogo.setText("Image: " + picked[0].getName());
                lblQrLogo.setForeground(StudioTheme.SUCCESS);
                btnQrImgClear.setEnabled(true);
                btnWifiShare.setEnabled(true);
                btnUploadOnline.setEnabled(true);
                previewBox.repaint();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dlg, "Could not load image:\n" + ex.getMessage(),
                        "QR Image Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        btnQrImgClear.addActionListener(e -> {
            qrLogo[0] = null;
            qrLogoFile[0] = null;
            lblQrLogo.setText("No center image selected");
            lblQrLogo.setForeground(StudioTheme.TEXT_MUTED);
            btnQrImgClear.setEnabled(false);
            btnWifiShare.setEnabled(false);
            btnUploadOnline.setEnabled(false);
            previewBox.repaint();
        });

        btnWifiShare.addActionListener(e -> {
            if (qrLogoFile[0] == null) return;
            try {
                String url = QrImageShare.shareOnLocalWifi(qrLogoFile[0], tfCap.getText());
                cmbType.setSelectedItem("Image Link (Opens Photo)");
                tfUrl.setText(url);
                lblQrLogo.setText("Live Wi-Fi: " + url);
                lblQrLogo.setForeground(StudioTheme.SUCCESS);
                setStatus("Hosting QR image on local Wi-Fi: " + url, StudioTheme.SUCCESS);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dlg, "Could not host on Wi-Fi:\n" + ex.getMessage(),
                        "Wi-Fi Share Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        btnUploadOnline.addActionListener(e -> {
            if (qrLogoFile[0] == null) return;
            btnUploadOnline.setEnabled(false);
            btnUploadOnline.setText("Uploading…");
            File target = qrLogoFile[0];
            Thread ut = new Thread(() -> {
                try {
                    String publicUrl = QrImageShare.uploadOnline(target);
                    SwingUtilities.invokeLater(() -> {
                        btnUploadOnline.setEnabled(true);
                        btnUploadOnline.setText("Upload Online");
                        cmbType.setSelectedItem("Image Link (Opens Photo)");
                        tfUrl.setText(publicUrl);
                        lblQrLogo.setText("Uploaded: " + publicUrl);
                        lblQrLogo.setForeground(StudioTheme.SUCCESS);
                        setStatus("Uploaded QR image online: " + publicUrl, StudioTheme.SUCCESS);
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        btnUploadOnline.setEnabled(true);
                        btnUploadOnline.setText("Upload Online");
                        JOptionPane.showMessageDialog(dlg, "Online upload failed:\n" + ex.getMessage()
                                        + "\n\nTip: Use 'Host on Wi-Fi' or paste any public image URL.",
                                "Upload Error", JOptionPane.ERROR_MESSAGE);
                    });
                }
            }, "ssp-qr-upload");
            ut.setDaemon(true);
            ut.start();
        });

        controls.add(l2); controls.add(Box.createVerticalStrut(4)); controls.add(tfCap);
        controls.add(Box.createVerticalStrut(10));
        controls.add(logoRow);
        controls.add(Box.createVerticalStrut(4));
        controls.add(lblQrLogo);
        controls.add(Box.createVerticalStrut(6));
        controls.add(shareRow);
        controls.add(Box.createVerticalStrut(10));
        controls.add(StudioTheme.formRow("QR Color", pickFg));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Background", pickBg));
        controls.add(Box.createVerticalGlue());

        Runnable refreshQr = () -> {
            String pl = buildPayload.get();
            lblEncoded.setText("Payload: " + (pl.length() > 34 ? pl.substring(0, 34) + "…" : pl));
            previewBox.repaint();
        };
        javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { refreshQr.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { refreshQr.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { refreshQr.run(); }
        };
        cmbType.addActionListener(e -> refreshQr.run());
        tfUrl.getDocument().addDocumentListener(dl);
        tfCap.getDocument().addDocumentListener(dl);
        pickFg.addChangeListener(previewBox::repaint);
        pickBg.addChangeListener(previewBox::repaint);

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton saveQrPng = new StudioButton("Save QR PNG", IconKind.SAVE, ButtonVariant.SECONDARY);
        saveQrPng.setToolTipText("Save a sharp full-resolution QR PNG ready for instant scanning");
        saveQrPng.addActionListener(e -> {
            String pl = buildPayload.get();
            File f = promptSaveFile(outputDir, "qr_code", "QR Code PNG", "png");
            if (f == null) return;
            try {
                BufferedImage qr = QrGenerator.renderQrSticker(pl, tfCap.getText(), pickFg.getColor(), pickBg.getColor(), 960, qrLogo[0]);
                engine.exportPngPreview(qr, f);
                setStatus("Saved QR PNG: " + f.getName(), StudioTheme.SUCCESS);
            } catch (Exception ex) {
                setStatus("Failed to save QR: " + ex.getMessage(), StudioTheme.DANGER);
            }
        });
        StudioButton add = new StudioButton(isEdit ? "Save Changes" : "Add to Sheet", IconKind.PLUS, ButtonVariant.PRIMARY);
        add.addActionListener(e -> {
            String pl = buildPayload.get();
            BufferedImage qr = QrGenerator.renderQrSticker(pl, tfCap.getText(), pickFg.getColor(), pickBg.getColor(), 640, qrLogo[0]);
            QrSpec spec = new QrSpec();
            spec.qrType = String.valueOf(cmbType.getSelectedItem());
            spec.value = tfUrl.getText();
            spec.caption = tfCap.getText();
            spec.fgColor = pickFg.getColor();
            spec.bgColor = pickBg.getColor();
            spec.centerLogo = qrLogo[0];
            spec.logoPath = qrLogoFile[0] != null ? qrLogoFile[0].getAbsolutePath() : null;
            spec.logoLabel = lblQrLogo.getText();
            commitGeneratedPhoto(editing, "qr_sticker.png", qr, it -> it.qrSpec = spec, "QR sticker");
            dlg.dispose();
        });
        refreshQr.run();
        foot.add(cancel); foot.add(saveQrPng); foot.add(add);
        dlg.add(hdr, BorderLayout.NORTH); dlg.add(previewBox, BorderLayout.CENTER);
        dlg.add(controls, BorderLayout.EAST); dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── #3 Ready-Made Stickers-on-Sheet Templates Library ────────────
    private void openTemplatesDialog() {
        JDialog dlg = new JDialog(this, "Sheet Templates Library", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 12));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(18, 22, 16, 22));

        JLabel hdr = new JLabel("Choose a Ready-Made Sticker Template");
        hdr.setFont(StudioTheme.FONT_TITLE);
        hdr.setForeground(StudioTheme.TEXT_PRIMARY);

        JPanel grid = new JPanel(new GridLayout(2, 3, 10, 10));
        grid.setOpaque(false);
        String[][] tpls = {
                { "Circle Seals (20×)", "A4 · 35 mm · 20 copies", "A4", "35", "20", "THANK YOU" },
                { "Jar Labels (12×)", "A4 · 50 mm · 12 copies", "A4", "50", "12", "HOMEMADE" },
                { "Business Cards (10×)", "Letter · 85 mm · 10 copies", "Letter", "85", "10", "STUDIO" },
                { "Packaging Seals (16×)", "A4 · 40 mm · 16 copies", "A4", "40", "16", "WITH LOVE" },
                { "Laptop Pack (6×)", "A4 · 75 mm · 6 copies", "A4", "75", "6", "CREATOR" },
                { "Clear Current Sheet", "Keep canvas & add your own", "A4", "50", "0", "" }
        };
        for (String[] tp : tpls) {
            StudioCard c = new StudioCard(5);
            c.setLayout(new GridLayout(2, 1, 0, 2));
            c.setBorder(new EmptyBorder(12, 14, 12, 14));
            c.setPreferredSize(new Dimension(170, 62));
            c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JLabel n = new JLabel(tp[0]);
            n.setFont(StudioTheme.FONT_BODY_BOLD);
            n.setForeground(StudioTheme.TEXT_PRIMARY);
            JLabel s = new JLabel(tp[1]);
            s.setFont(StudioTheme.FONT_MICRO);
            s.setForeground(StudioTheme.TEXT_MUTED);
            c.add(n); c.add(s);
            c.addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { c.setCardColors(StudioTheme.BG_CARD_HOVER, StudioTheme.ACCENT); }
                @Override public void mouseExited(MouseEvent e) { c.setCardColors(StudioTheme.BG_CARD, StudioTheme.BORDER); }
                @Override public void mouseClicked(MouseEvent e) {
                    dlg.dispose();
                    int copies = Integer.parseInt(tp[4]);
                    if (copies == 0) { clearAllPhotos(); return; }
                    pushUndo();
                    syncingCanvasSize = true;
                    cmbPreset.setSelectedItem(tp[2]);
                    double[] pwh = StickerEngine.PAGE_PRESETS.getOrDefault(tp[2], new double[]{210, 297});
                    spnCustomW.setValue(pwh[0]);
                    spnCustomH.setValue(pwh[1]);
                    syncingCanvasSize = false;
                    BufferedImage art = StudioExtras.renderCurvedText(tp[5], "Segoe UI", 520,
                            Color.WHITE, StudioTheme.ACCENT, Color.WHITE, 12);
                    PhotoItem it = new PhotoItem();
                    it.name = tp[5].toLowerCase(Locale.US).replace(' ', '_') + ".png";
                    it.originalImg = art;
                    it.img = art;
                    BadgeSpec bs = new BadgeSpec();
                    bs.topText = tp[5]; bs.bottomText = ""; bs.fontFamily = "Segoe UI";
                    bs.textColor = Color.WHITE; bs.badgeColor = StudioTheme.ACCENT; bs.borderColor = Color.WHITE;
                    bs.logoName = "No logo selected"; bs.logoScalePct = 92;
                    it.badgeSpec = bs;
                    it.copies = copies;
                    it.targetWMm = Double.parseDouble(tp[3]);
                    it.sizeMode = "Custom mm";
                    loadedPhotos.clear();
                    loadedPhotos.add(it);
                    markDirty();
                    manualPlacements.clear();
                    updateSheetSpecBadge();
                    renderPhotosList();
                    runProcessing();
                    setStatus("Loaded template: " + tp[0], StudioTheme.SUCCESS);
                }
            });
            grid.add(c);
        }

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bot.setOpaque(false);
        StudioButton close = new StudioButton("Close", null, ButtonVariant.SECONDARY);
        close.addActionListener(e -> dlg.dispose());
        bot.add(close);
        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(grid, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── Live In-App Update Banner & Hot-Reload ───────────────────────
    private JPanel buildUpdateBanner() {
        JPanel banner = new JPanel(new BorderLayout(10, 0));
        banner.setBackground(new Color(26, 62, 102));
        banner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.ACCENT),
                new EmptyBorder(6, 14, 6, 14)));
        lblUpdateText = new JLabel(" ");
        lblUpdateText.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblUpdateText.setForeground(Color.WHITE);

        JPanel acts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        acts.setOpaque(false);
        btnUpdateNow = new StudioButton("Update Now", IconKind.DOWNLOAD, ButtonVariant.PRIMARY);
        btnUpdateNow.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnUpdateNow.setPreferredSize(new Dimension(118, 24));
        btnUpdateNow.addActionListener(e -> performInPlaceUpdate());

        StudioButton bDismiss = new StudioButton("×", null, ButtonVariant.GHOST);
        bDismiss.setFont(StudioTheme.FONT_SMALL_BOLD);
        bDismiss.setPreferredSize(new Dimension(28, 24));
        bDismiss.setToolTipText("Dismiss update notice");
        bDismiss.addActionListener(e -> banner.setVisible(false));

        acts.add(btnUpdateNow);
        acts.add(bDismiss);
        banner.add(lblUpdateText, BorderLayout.CENTER);
        banner.add(acts, BorderLayout.EAST);
        banner.setVisible(false);
        return banner;
    }

    private void startBackgroundUpdateCheck(boolean userInitiated) {
        if (userInitiated) {
            setStatus("Checking for updates…", StudioTheme.CYAN);
        }
        Thread t = new Thread(() -> {
            if (!userInitiated) {
                try { Thread.sleep(2000); } catch (InterruptedException ignored) { return; }
            }
            AutoUpdater.UpdateInfo info = AutoUpdater.checkForUpdates();
            SwingUtilities.invokeLater(() -> {
                if (info != null) {
                    pendingUpdate = info;
                    lblUpdateText.setText("Update v" + info.latestVersion + " available — " + info.shortDescription);
                    lblUpdateText.setToolTipText(info.title + " — " + info.shortDescription);
                    updateBanner.setVisible(true);
                    updateBanner.revalidate();
                    setStatus("Update v" + info.latestVersion + " available", StudioTheme.ACCENT_HOVER);
                } else if (userInitiated) {
                    JOptionPane.showMessageDialog(this,
                            "You are running the latest version (v" + AutoUpdater.CURRENT_VERSION + ").",
                            "Up to Date", JOptionPane.INFORMATION_MESSAGE);
                    setStatus("Up to date (v" + AutoUpdater.CURRENT_VERSION + ")", StudioTheme.SUCCESS);
                }
            });
        }, "ssp-update-check");
        t.setDaemon(true);
        t.start();
    }

    private void performInPlaceUpdate() {
        AutoUpdater.UpdateInfo info = pendingUpdate;
        if (info == null) return;
        btnUpdateNow.setEnabled(false);
        btnUpdateNow.setText("Updating…");

        Thread t = new Thread(() -> {
            try {
                File updatesDir = new File(new File(System.getProperty("user.home"), ".sticker_studio_pro"), "updates");
                File staged = AutoUpdater.downloadAndVerify(info, updatesDir,
                        msg -> SwingUtilities.invokeLater(() -> lblUpdateText.setText(msg)));

                SwingUtilities.invokeLater(() -> {
                    lblUpdateText.setText("Launching v" + info.latestVersion + "…");
                    if (AutoUpdater.hotLaunchInPlace(staged)) {
                        setStatus("Updated to v" + info.latestVersion + " in place", StudioTheme.SUCCESS);
                        dispose();
                    } else {
                        btnUpdateNow.setEnabled(true);
                        btnUpdateNow.setText("Update Now");
                        JOptionPane.showMessageDialog(this,
                                "Update downloaded and verified at:\n" + staged.getAbsolutePath()
                                        + "\nReopen the app to finish switching.",
                                "Update Ready", JOptionPane.INFORMATION_MESSAGE);
                    }
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    btnUpdateNow.setEnabled(true);
                    btnUpdateNow.setText("Update Now");
                    lblUpdateText.setText("Update failed: " + ex.getMessage());
                    JOptionPane.showMessageDialog(this,
                            "Could not apply update:\n" + ex.getMessage(),
                            "Update Error", JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "ssp-update-install");
        t.setDaemon(true);
        t.start();
    }

    // ── #8 Auto-Save Crash Recovery Banner ───────────────────────────
    private JPanel buildRecoveryBanner() {
        JPanel banner = new JPanel(new BorderLayout(10, 0));
        banner.setBackground(StudioTheme.ACCENT_SOFT);
        banner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.ACCENT),
                new EmptyBorder(6, 14, 6, 14)));
        JLabel msg = new JLabel("Previous auto-saved session found. Restore your last sheet?");
        msg.setFont(StudioTheme.FONT_SMALL_BOLD);
        msg.setForeground(StudioTheme.TEXT_PRIMARY);
        JPanel acts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        acts.setOpaque(false);
        StudioButton bRestore = new StudioButton("Restore Session", IconKind.UNDO, ButtonVariant.PRIMARY);
        bRestore.setFont(StudioTheme.FONT_SMALL_BOLD);
        bRestore.setPreferredSize(new Dimension(126, 24));
        bRestore.addActionListener(e -> {
            banner.setVisible(false);
            loadProjectFile(RECOVERY_FILE);
        });
        StudioButton bDismiss = new StudioButton("Dismiss", null, ButtonVariant.GHOST);
        bDismiss.setFont(StudioTheme.FONT_SMALL);
        bDismiss.setPreferredSize(new Dimension(68, 24));
        bDismiss.addActionListener(e -> {
            banner.setVisible(false);
            try { RECOVERY_FILE.delete(); } catch (Exception ignored) {}
        });
        acts.add(bRestore);
        acts.add(bDismiss);
        banner.add(msg, BorderLayout.WEST);
        banner.add(acts, BorderLayout.EAST);
        banner.setVisible(RECOVERY_FILE.isFile());
        return banner;
    }

    private void applyLoadedProject(Map<String, Object> data, String statusMsg) throws Exception {
        Properties s = (Properties) data.get("settings");
        @SuppressWarnings("unchecked")
        List<StudioExtras.SavedPhoto> list = (List<StudioExtras.SavedPhoto>) data.get("photos");
        pushUndo();
        loadedPhotos.clear();
        for (StudioExtras.SavedPhoto sp : list) {
            BufferedImage img = engine.loadImage(sp.pngBytes);
            BufferedImage aux = sp.auxPngBytes != null ? engine.loadImage(sp.auxPngBytes) : null;
            PhotoItem it = new PhotoItem();
            it.name = sp.name;
            it.originalImg = img;
            it.img = img;
            it.copies = sp.copies;
            it.sizeMode = sp.sizeMode;
            it.targetWMm = sp.targetWMm;
            it.rotationDeg = sp.rotationDeg;
            it.flipH = sp.flipH;
            it.flipV = sp.flipV;
            decodeItemSpecs(it, sp.specProps, aux);
            loadedPhotos.add(it);
        }
        if (s != null) {
            syncingCanvasSize = true;
            cmbPreset.setSelectedItem(s.getProperty("pagePreset", "A4"));
            spnCustomW.setValue(clampDouble(s.getProperty("canvasW"), 210.0, 50.0, 2000.0));
            spnCustomH.setValue(clampDouble(s.getProperty("canvasH"), 297.0, 50.0, 2000.0));
            cmbDpi.setSelectedItem(s.getProperty("dpi", "300 DPI"));
            spnOffset.setValue(clampDouble(s.getProperty("offset"), 2.0, 0.0, 15.0));
            spnSpacing.setValue(clampDouble(s.getProperty("spacing"), 5.0, 1.0, 30.0));
            spnMargin.setValue(clampDouble(s.getProperty("margin"), 10.0, 2.0, 40.0));
            syncingCanvasSize = false;
        }
        manualPlacements.clear();
        updateSheetSpecBadge();
        renderPhotosList();
        runProcessing();
        setStatus(statusMsg, StudioTheme.SUCCESS);
    }

    private void loadProjectFile(File projFile) {
        try {
            applyLoadedProject(StudioExtras.loadEncryptedProject(projFile), "Restored session: " + projFile.getName());
        } catch (Exception ex) {
            setStatus("Recovery failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void openBarcodeDialog() {
        openBarcodeDialog(null);
    }

    private void openBarcodeDialog(PhotoItem editing) {
        boolean isEdit = editing != null && editing.barcodeSpec != null;
        BarcodeSpec initBar = isEdit ? editing.barcodeSpec : null;
        JDialog dlg = new JDialog(this, isEdit ? "Edit Code 39 Barcode" : "Code 39 Barcode Sticker Studio", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(720, 400);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel title = new JLabel(isEdit ? "Edit Code 39 Barcode" : "Code 39 Barcode Sticker Studio");
        title.setFont(StudioTheme.FONT_TITLE);
        title.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel badge = new JLabel("ISO/IEC 16388 · 12× Quiet Zone");
        badge.setFont(StudioTheme.FONT_MICRO);
        badge.setForeground(StudioTheme.SUCCESS);
        hdr.add(title, BorderLayout.WEST);
        hdr.add(badge, BorderLayout.EAST);

        JTextField tfCode = new JTextField(initBar != null && initBar.code != null ? initBar.code : "SSP-2026-01", 20);
        tfCode.setBackground(StudioTheme.BG_INPUT);
        tfCode.setForeground(StudioTheme.TEXT_PRIMARY);
        tfCode.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfCode.setFont(StudioTheme.FONT_BODY_BOLD);
        tfCode.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));

        JTextField tfLabel = new JTextField(initBar != null && initBar.caption != null ? initBar.caption : "", 20);
        tfLabel.setBackground(StudioTheme.BG_INPUT);
        tfLabel.setForeground(StudioTheme.TEXT_PRIMARY);
        tfLabel.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfLabel.setFont(StudioTheme.FONT_BODY);
        tfLabel.setToolTipText("Leave blank to show the barcode value underneath");
        tfLabel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));

        int initBarH = initBar != null ? Math.max(70, Math.min(220, initBar.barHeight)) : 130;
        JSlider sldHeight = new JSlider(70, 220, initBarH);
        sldHeight.setOpaque(false);
        JLabel lblH = new JLabel(initBarH + " px");
        lblH.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblH.setForeground(StudioTheme.TEXT_SECONDARY);
        lblH.setPreferredSize(new Dimension(48, 20));
        lblH.setHorizontalAlignment(SwingConstants.RIGHT);

        JPanel previewBox = createPreviewBox("LIVE SCANNABLE PREVIEW", () ->
                StudioExtras.renderBarcodeSticker(tfCode.getText(), tfLabel.getText(), sldHeight.getValue()));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(280, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 14, 14, 14)));

        JLabel lCode = new JLabel("Barcode Value (A-Z, 0-9, - . $ / + %)");
        lCode.setFont(StudioTheme.FONT_MICRO);
        lCode.setForeground(StudioTheme.TEXT_MUTED);
        lCode.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(lCode);
        controls.add(Box.createVerticalStrut(3));
        tfCode.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfCode.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        controls.add(tfCode);
        controls.add(Box.createVerticalStrut(10));

        JLabel lCap = new JLabel("Caption Under Barcode (optional)");
        lCap.setFont(StudioTheme.FONT_MICRO);
        lCap.setForeground(StudioTheme.TEXT_MUTED);
        lCap.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(lCap);
        controls.add(Box.createVerticalStrut(3));
        tfLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        controls.add(tfLabel);
        controls.add(Box.createVerticalStrut(12));

        JPanel hWrap = new JPanel(new BorderLayout(6, 0));
        hWrap.setOpaque(false);
        hWrap.add(sldHeight, BorderLayout.CENTER);
        hWrap.add(lblH, BorderLayout.EAST);
        controls.add(StudioTheme.formRow("Bar Height", hWrap));
        controls.add(Box.createVerticalStrut(10));

        JLabel tip = new JLabel("<html>Sharp non-AA bars · Centered stop/start<br/>No trailing gap · Scan-ready quiet zones</html>");
        tip.setFont(StudioTheme.FONT_MICRO);
        tip.setForeground(StudioTheme.TEXT_MUTED);
        tip.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(tip);
        controls.add(Box.createVerticalGlue());

        javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
        };
        tfCode.getDocument().addDocumentListener(dl);
        tfLabel.getDocument().addDocumentListener(dl);
        sldHeight.addChangeListener(e -> {
            lblH.setText(sldHeight.getValue() + " px");
            previewBox.repaint();
        });

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton add = new StudioButton(isEdit ? "Save Changes" : "Add to Sheet", IconKind.PLUS, ButtonVariant.PRIMARY);
        add.addActionListener(e -> {
            String code = tfCode.getText();
            if (code == null || code.isBlank()) return;
            BufferedImage img = StudioExtras.renderBarcodeSticker(code, tfLabel.getText(), sldHeight.getValue());
            BarcodeSpec spec = new BarcodeSpec();
            spec.code = code;
            spec.caption = tfLabel.getText();
            spec.barHeight = sldHeight.getValue();
            String nm = "barcode_" + code.trim().replaceAll("[^A-Za-z0-9_-]", "") + ".png";
            commitGeneratedPhoto(editing, nm, img, it -> it.barcodeSpec = spec, "Code 39 barcode");
            dlg.dispose();
        });
        foot.add(cancel);
        foot.add(add);

        JScrollPane controlsScroll = new JScrollPane(controls);
        controlsScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));
        controlsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        controlsScroll.getVerticalScrollBar().setUnitIncrement(14);
        controlsScroll.setPreferredSize(new Dimension(314, 0));
        controlsScroll.getViewport().setBackground(StudioTheme.BG_PANEL);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewBox, BorderLayout.CENTER);
        dlg.add(controlsScroll, BorderLayout.EAST);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private void openCurvedTextDialog() {
        openCurvedTextDialog(null);
    }

    private void openCurvedTextDialog(PhotoItem editing) {
        boolean isEdit = editing != null && editing.badgeSpec != null;
        BadgeSpec initBadge = isEdit ? editing.badgeSpec : null;
        JDialog dlg = new JDialog(this, isEdit ? "Edit Custom Logo / Circle Badge" : "Custom Logo / Circle Badge Studio", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(780, 520);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel t = new JLabel(isEdit ? "Edit Custom Logo / Circle Badge" : "Custom Logo / Circle Badge Studio");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        hdr.add(t, BorderLayout.WEST);

        JTextField tfTop = new JTextField(initBadge != null && initBadge.topText != null ? initBadge.topText : "HANDMADE WITH LOVE", 22);
        tfTop.setBackground(StudioTheme.BG_INPUT);
        tfTop.setForeground(StudioTheme.TEXT_PRIMARY);
        tfTop.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfTop.setFont(StudioTheme.FONT_BODY_BOLD);
        tfTop.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));

        JTextField tfBot = new JTextField(initBadge != null && initBadge.bottomText != null ? initBadge.bottomText : "", 22);
        tfBot.setBackground(StudioTheme.BG_INPUT);
        tfBot.setForeground(StudioTheme.TEXT_PRIMARY);
        tfBot.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfBot.setFont(StudioTheme.FONT_BODY);
        tfBot.setToolTipText("Optional bottom curved text (e.g. EST. 2026)");
        tfBot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));

        JComboBox<String> cmbFont = StudioTheme.createFontComboBox();
        if (initBadge != null && initBadge.fontFamily != null) {
            cmbFont.setSelectedItem(initBadge.fontFamily);
        }
        ColorPickerField pickText = new ColorPickerField(initBadge != null && initBadge.textColor != null ? initBadge.textColor : Color.WHITE);
        ColorPickerField pickBg = new ColorPickerField(initBadge != null && initBadge.badgeColor != null ? initBadge.badgeColor : StudioTheme.ACCENT);
        ColorPickerField pickBorder = new ColorPickerField(initBadge != null && initBadge.borderColor != null ? initBadge.borderColor : Color.WHITE);

        final BufferedImage[] logoHolder = { initBadge != null ? initBadge.logoImg : null };
        final String[] logoNameHolder = { initBadge != null && initBadge.logoName != null ? initBadge.logoName : "No logo selected" };
        JLabel lblLogoName = new JLabel(logoHolder[0] != null ? "Logo: " + logoNameHolder[0] : "No logo selected");
        lblLogoName.setFont(StudioTheme.FONT_MICRO);
        lblLogoName.setForeground(logoHolder[0] != null ? StudioTheme.SUCCESS : StudioTheme.TEXT_MUTED);
        lblLogoName.setAlignmentX(Component.LEFT_ALIGNMENT);

        int initScale = initBadge != null ? Math.max(40, Math.min(220, initBadge.logoScalePct)) : 92;
        JSlider sldLogoScale = new JSlider(40, 220, initScale);
        sldLogoScale.setOpaque(false);
        sldLogoScale.setEnabled(logoHolder[0] != null);
        JLabel lblScaleVal = new JLabel(initScale + "%");
        lblScaleVal.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblScaleVal.setForeground(StudioTheme.TEXT_SECONDARY);
        lblScaleVal.setPreferredSize(new Dimension(38, 20));
        lblScaleVal.setHorizontalAlignment(SwingConstants.RIGHT);

        JPanel previewBox = createPreviewBox("LIVE BADGE PREVIEW", () ->
                StudioExtras.renderCurvedText(
                        tfTop.getText(),
                        tfBot.getText(),
                        (String) cmbFont.getSelectedItem(),
                        460,
                        pickText.getColor(),
                        pickBg.getColor(),
                        pickBorder.getColor(),
                        12,
                        logoHolder[0],
                        sldLogoScale.getValue() / 100.0));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(304, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 14, 14, 14)));

        JLabel lTop = new JLabel("Top Arc Text");
        lTop.setFont(StudioTheme.FONT_MICRO);
        lTop.setForeground(StudioTheme.TEXT_MUTED);
        lTop.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(lTop);
        controls.add(Box.createVerticalStrut(3));
        tfTop.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfTop.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        controls.add(tfTop);
        controls.add(Box.createVerticalStrut(8));

        JLabel lBot = new JLabel("Bottom Arc Text (optional)");
        lBot.setFont(StudioTheme.FONT_MICRO);
        lBot.setForeground(StudioTheme.TEXT_MUTED);
        lBot.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(lBot);
        controls.add(Box.createVerticalStrut(3));
        tfBot.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfBot.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        controls.add(tfBot);
        controls.add(Box.createVerticalStrut(10));

        // Center Logo / Image picker controls
        JPanel logoBtnRow = new JPanel(new GridLayout(1, 2, 6, 0));
        logoBtnRow.setOpaque(false);
        logoBtnRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        logoBtnRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        StudioButton btnPickLogo = new StudioButton("Add Logo…", IconKind.FILE_IMG, ButtonVariant.PRIMARY);
        btnPickLogo.setFont(StudioTheme.FONT_SMALL_BOLD);
        StudioButton btnClearLogo = new StudioButton("Remove", IconKind.TRASH, ButtonVariant.SECONDARY);
        btnClearLogo.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnClearLogo.setEnabled(logoHolder[0] != null);
        logoBtnRow.add(btnPickLogo);
        logoBtnRow.add(btnClearLogo);
        controls.add(logoBtnRow);
        controls.add(Box.createVerticalStrut(4));
        controls.add(lblLogoName);
        controls.add(Box.createVerticalStrut(6));
        JPanel scaleWrap = new JPanel(new BorderLayout(6, 0));
        scaleWrap.setOpaque(false);
        scaleWrap.add(sldLogoScale, BorderLayout.CENTER);
        scaleWrap.add(lblScaleVal, BorderLayout.EAST);
        controls.add(StudioTheme.formRow("Logo Scale", scaleWrap));
        controls.add(Box.createVerticalStrut(10));

        controls.add(StudioTheme.formRow("Font (↑↓ / scroll)", cmbFont));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Text Color", pickText));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Badge Color", pickBg));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Border Color", pickBorder));
        controls.add(Box.createVerticalStrut(8));
        JLabel tip = new JLabel("Use ↑ / ↓ keys to preview fonts · Type #HEX codes");
        tip.setFont(StudioTheme.FONT_MICRO);
        tip.setForeground(StudioTheme.TEXT_MUTED);
        tip.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(tip);
        controls.add(Box.createVerticalGlue());

        btnPickLogo.addActionListener(e -> {
            File[] picked = StudioImagePicker.showOpenDialog(StickerStudioApp.this, "Select Logo or Image");
            if (picked == null || picked.length == 0) return;
            File f = picked[0];
            try {
                SecurityGuard.validateImageFile(f);
                BufferedImage img = engine.loadImage(f);
                if (img == null) throw new Exception("Unsupported image format.");
                logoHolder[0] = img;
                logoNameHolder[0] = f.getName();
                lblLogoName.setText("Logo: " + f.getName());
                lblLogoName.setForeground(StudioTheme.SUCCESS);
                btnClearLogo.setEnabled(true);
                sldLogoScale.setEnabled(true);
                previewBox.repaint();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(dlg, "Could not load logo image:\n" + ex.getMessage(),
                        "Logo Load Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        btnClearLogo.addActionListener(e -> {
            logoHolder[0] = null;
            logoNameHolder[0] = "No logo selected";
            lblLogoName.setText("No logo selected");
            lblLogoName.setForeground(StudioTheme.TEXT_MUTED);
            btnClearLogo.setEnabled(false);
            sldLogoScale.setEnabled(false);
            previewBox.repaint();
        });

        javax.swing.event.DocumentListener dl = new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
        };
        tfTop.getDocument().addDocumentListener(dl);
        tfBot.getDocument().addDocumentListener(dl);
        sldLogoScale.addChangeListener(e -> {
            lblScaleVal.setText(sldLogoScale.getValue() + "%");
            previewBox.repaint();
        });
        cmbFont.addActionListener(e -> previewBox.repaint());
        pickText.addChangeListener(previewBox::repaint);
        pickBg.addChangeListener(previewBox::repaint);
        pickBorder.addChangeListener(previewBox::repaint);

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton add = new StudioButton(isEdit ? "Save Changes" : "Add to Sheet", IconKind.PLUS, ButtonVariant.PRIMARY);
        add.addActionListener(e -> {
            if (tfTop.getText().isBlank() && tfBot.getText().isBlank() && logoHolder[0] == null) return;
            BufferedImage img = StudioExtras.renderCurvedText(
                    tfTop.getText(),
                    tfBot.getText(),
                    (String) cmbFont.getSelectedItem(),
                    800,
                    pickText.getColor(),
                    pickBg.getColor(),
                    pickBorder.getColor(),
                    16,
                    logoHolder[0],
                    sldLogoScale.getValue() / 100.0);
            BadgeSpec spec = new BadgeSpec();
            spec.topText = tfTop.getText();
            spec.bottomText = tfBot.getText();
            spec.fontFamily = (String) cmbFont.getSelectedItem();
            spec.textColor = pickText.getColor();
            spec.badgeColor = pickBg.getColor();
            spec.borderColor = pickBorder.getColor();
            spec.logoImg = logoHolder[0];
            spec.logoName = logoNameHolder[0];
            spec.logoScalePct = sldLogoScale.getValue();
            String nm = logoHolder[0] != null ? "custom_logo_badge.png" : "curved_badge.png";
            commitGeneratedPhoto(editing, nm, img, it -> it.badgeSpec = spec, "logo badge (" + spec.fontFamily + ")");
            dlg.dispose();
        });
        foot.add(cancel);
        foot.add(add);

        JScrollPane controlsScroll = new JScrollPane(controls);
        controlsScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));
        controlsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        controlsScroll.getVerticalScrollBar().setUnitIncrement(14);
        controlsScroll.setPreferredSize(new Dimension(314, 0));
        controlsScroll.getViewport().setBackground(StudioTheme.BG_PANEL);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewBox, BorderLayout.CENTER);
        dlg.add(controlsScroll, BorderLayout.EAST);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private void openBatchLabelsDialog() {
        JTextArea area = new JTextArea("Alice\nBob\nCharlie\nDavid\nEmma", 7, 28);
        area.setBackground(StudioTheme.BG_INPUT);
        area.setForeground(StudioTheme.TEXT_PRIMARY);
        area.setCaretColor(StudioTheme.ACCENT_HOVER);
        area.setFont(StudioTheme.FONT_BODY);
        JComboBox<String> cmbFont = StudioTheme.createFontComboBox();
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setOpaque(false);
        p.add(new JScrollPane(area), BorderLayout.CENTER);
        p.add(StudioTheme.formRow("Font (all system)", cmbFont), BorderLayout.SOUTH);
        int opt = JOptionPane.showConfirmDialog(this, p,
                "Paste Names / Labels (one per line or comma-separated)", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opt != JOptionPane.OK_OPTION) return;
        String raw = area.getText();
        if (raw == null || raw.isBlank()) return;
        String fontFam = (String) cmbFont.getSelectedItem();
        String[] parts = raw.split("[,\\r\\n]+");
        pushUndo();
        int count = 0;
        for (String s : parts) {
            String nm = s.trim();
            if (nm.isEmpty()) continue;
            BufferedImage img = StudioExtras.renderLabelSticker(nm, fontFam, Color.WHITE, new Color(25, 25, 25), 54);
            PhotoItem it = new PhotoItem();
            it.name = nm.replaceAll("[^A-Za-z0-9 _-]", "") + ".png";
            it.originalImg = img;
            it.img = img;
            BatchLabelSpec bs = new BatchLabelSpec();
            bs.text = nm;
            bs.fontFamily = fontFam;
            bs.bgColor = Color.WHITE;
            bs.fgColor = new Color(25, 25, 25);
            bs.fontSize = 54;
            it.batchLabelSpec = bs;
            loadedPhotos.add(it);
            count++;
        }
        if (count > 0) {
            markDirty();
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Generated " + count + " batch label sticker(s) with " + fontFam, StudioTheme.SUCCESS);
        }
    }

    private void saveProjectAction() {
        if (loadedPhotos.isEmpty()) {
            setStatus("Add photos before saving a project", StudioTheme.WARNING);
            return;
        }
        File f = promptSaveFile(outputDir, "sticker_project", "Encrypted Project (.ssp)", "ssp");
        if (f == null) return;
        try {
            Properties s = new Properties();
            s.setProperty("pagePreset", String.valueOf(cmbPreset.getSelectedItem()));
            s.setProperty("canvasW", String.valueOf(((Number) spnCustomW.getValue()).doubleValue()));
            s.setProperty("canvasH", String.valueOf(((Number) spnCustomH.getValue()).doubleValue()));
            s.setProperty("dpi", String.valueOf(cmbDpi.getSelectedItem()));
            s.setProperty("offset", String.valueOf(((Number) spnOffset.getValue()).doubleValue()));
            s.setProperty("spacing", String.valueOf(((Number) spnSpacing.getValue()).doubleValue()));
            s.setProperty("margin", String.valueOf(((Number) spnMargin.getValue()).doubleValue()));
            StudioExtras.saveEncryptedProject(f, loadedPhotos, s);
            dirty = false;
            setStatus("Saved encrypted project: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Project save failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    @SuppressWarnings("unchecked")
    private void openProjectAction() {
        JFileChooser fc = new JFileChooser(outputDir);
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Sticker Studio Project (*.ssp)", "ssp"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION || fc.getSelectedFile() == null) return;
        try {
            applyLoadedProject(StudioExtras.loadEncryptedProject(fc.getSelectedFile()),
                    "Opened project: " + fc.getSelectedFile().getName());
        } catch (Exception ex) {
            setStatus("Failed to open project: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void exportDualLayerSvgAction() {
        File f = chooseSave("sticker_dual_layer.svg", "Dual-Layer SVG (KissCut + DieCut)", "svg");
        if (f == null) return;
        try {
            StudioExtras.exportDualLayerSvg(pageW, pageH, engine.dpi, sheetPolys, 2.0, f);
            setStatus("Saved dual-layer SVG: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Dual-layer SVG failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void exportWatermarkedProofAction() {
        if (previewImg == null) { setStatus("Add photos first", StudioTheme.WARNING); return; }
        File f = promptSaveFile(outputDir, "client_proof", "Watermarked Proof PNG", "png");
        if (f == null) return;
        try {
            BufferedImage proof = StudioExtras.renderWatermarkedProof(previewImg, "SAMPLE PROOF");
            engine.exportPngPreview(proof, f);
            setStatus("Saved watermarked client proof: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Proof export failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void exportJobSlipAction() {
        String cust = JOptionPane.showInputDialog(this, "Customer / Order name (optional):", "");
        if (cust == null) return;
        File f = promptSaveFile(outputDir, "job_ticket", "Job Ticket PNG", "png");
        if (f == null) return;
        try {
            double[] wh = currentCanvasSizeMm();
            int pages = Math.max(1, multiPages != null ? multiPages.size() : 1);
            int total = multiPages != null && !multiPages.isEmpty()
                    ? multiPages.stream().mapToInt(pg -> pg.placedCount).sum()
                    : loadedPhotos.stream().mapToInt(ph -> ph.copies).sum();
            BufferedImage slip = StudioExtras.renderJobSlip(cust, String.valueOf(cmbPreset.getSelectedItem()),
                    wh[0], wh[1], engine.dpi, pages, total,
                    ((Number) spnOffset.getValue()).doubleValue(),
                    ((Number) spnMargin.getValue()).doubleValue(),
                    ((Number) spnSpacing.getValue()).doubleValue());
            engine.exportPngPreview(slip, f);
            setStatus("Saved job ticket: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Job ticket export failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private int resolvePhotoIdxFromPlacement(int sourceIdx) {
        if (sourceIdx >= 0 && sourceIdx < lastItemToPhotoIdx.size()) {
            int mapped = lastItemToPhotoIdx.get(sourceIdx);
            if (mapped >= 0 && mapped < loadedPhotos.size()) return mapped;
        }
        return (sourceIdx >= 0 && sourceIdx < loadedPhotos.size()) ? sourceIdx : -1;
    }

    private void editPhotoItem(int idx) {
        if (idx < 0 || idx >= loadedPhotos.size()) return;
        PhotoItem it = loadedPhotos.get(idx);
        if (it.textSpec != null) {
            openTextStickerDialog(it);
        } else if (it.shapeSpec != null) {
            openShapeCropDialog(it);
        } else if (it.qrSpec != null) {
            openQrStickerDialog(it);
        } else if (it.barcodeSpec != null) {
            openBarcodeDialog(it);
        } else if (it.badgeSpec != null) {
            openCurvedTextDialog(it);
        } else if (it.batchLabelSpec != null) {
            openBatchLabelEditDialog(it);
        }
    }

    private void openBatchLabelEditDialog(PhotoItem editing) {
        if (editing == null || editing.batchLabelSpec == null) return;
        BatchLabelSpec init = editing.batchLabelSpec;
        JDialog dlg = new JDialog(this, "Edit Pill Label Sticker", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(680, 400);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel t = new JLabel("Edit Pill Label Sticker");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        hdr.add(t, BorderLayout.WEST);

        JTextField tfName = new JTextField(init.text != null ? init.text : "LABEL", 20);
        tfName.setBackground(StudioTheme.BG_INPUT);
        tfName.setForeground(StudioTheme.TEXT_PRIMARY);
        tfName.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfName.setFont(StudioTheme.FONT_BODY_BOLD);
        tfName.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(6, 10, 6, 10)));
        JComboBox<String> cmbFont = StudioTheme.createFontComboBox();
        if (init.fontFamily != null) cmbFont.setSelectedItem(init.fontFamily);
        ColorPickerField pickBg = new ColorPickerField(init.bgColor != null ? init.bgColor : Color.WHITE);
        ColorPickerField pickFg = new ColorPickerField(init.fgColor != null ? init.fgColor : new Color(25, 25, 25));
        JSlider slSize = StudioTheme.createSlider(24, 110, Math.max(24, Math.min(110, init.fontSize)));

        java.util.function.Supplier<BufferedImage> renderPill = () ->
                StudioExtras.renderLabelSticker(tfName.getText(), (String) cmbFont.getSelectedItem(),
                        pickBg.getColor(), pickFg.getColor(), slSize.getValue());
        JPanel previewBox = createPreviewBox("PILL LABEL PREVIEW", renderPill);

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(280, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 14, 14, 14)));
        JLabel lName = new JLabel("Label Text");
        lName.setFont(StudioTheme.FONT_MICRO);
        lName.setForeground(StudioTheme.TEXT_MUTED);
        lName.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfName.setAlignmentX(Component.LEFT_ALIGNMENT);
        tfName.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        controls.add(lName); controls.add(Box.createVerticalStrut(3)); controls.add(tfName);
        controls.add(Box.createVerticalStrut(10));
        controls.add(StudioTheme.formRow("Font", cmbFont));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Text Color", pickFg));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Pill Color", pickBg));
        controls.add(Box.createVerticalStrut(8));
        controls.add(sliderRow("Font Size", slSize, v -> v + " px"));
        controls.add(Box.createVerticalGlue());

        Runnable upd = previewBox::repaint;
        tfName.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { upd.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { upd.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { upd.run(); }
        });
        cmbFont.addActionListener(e -> upd.run());
        pickBg.addChangeListener(upd);
        pickFg.addChangeListener(upd);
        slSize.addChangeListener(e -> upd.run());

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton save = new StudioButton("Save Changes", IconKind.PLUS, ButtonVariant.PRIMARY);
        save.addActionListener(e -> {
            String txt = tfName.getText() == null || tfName.getText().isBlank() ? "LABEL" : tfName.getText().trim();
            BufferedImage img = renderPill.get();
            BatchLabelSpec spec = new BatchLabelSpec();
            spec.text = txt;
            spec.fontFamily = (String) cmbFont.getSelectedItem();
            spec.bgColor = pickBg.getColor();
            spec.fgColor = pickFg.getColor();
            spec.fontSize = slSize.getValue();
            String nm = txt.replaceAll("[^A-Za-z0-9 _-]", "") + ".png";
            if (nm.equals(".png")) nm = "label.png";
            commitGeneratedPhoto(editing, nm, img, it -> it.batchLabelSpec = spec, "pill label");
            dlg.dispose();
        });
        foot.add(cancel);
        foot.add(save);

        JScrollPane controlsScroll = new JScrollPane(controls);
        controlsScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));
        controlsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        controlsScroll.getVerticalScrollBar().setUnitIncrement(14);
        controlsScroll.setPreferredSize(new Dimension(314, 0));
        controlsScroll.getViewport().setBackground(StudioTheme.BG_PANEL);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewBox, BorderLayout.CENTER);
        dlg.add(controlsScroll, BorderLayout.EAST);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── Text / Label Sticker Tool (New & Re-Editable) ────────────────
    private void openTextStickerDialog() {
        openTextStickerDialog(null);
    }

    private void openTextStickerDialog(PhotoItem editing) {
        boolean isEdit = editing != null && editing.textSpec != null;
        JDialog dlg = new JDialog(this, isEdit ? "Edit Text Sticker" : "Create Text Sticker", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(760, 480);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel t = new JLabel(isEdit ? "Edit Text Sticker" : "Text / Label Sticker");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        hdr.add(t, BorderLayout.WEST);

        JTextArea tfText = new JTextArea(isEdit ? editing.textSpec.text : "YOUR TEXT", 3, 20);
        tfText.setBackground(StudioTheme.BG_INPUT);
        tfText.setForeground(StudioTheme.TEXT_PRIMARY);
        tfText.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfText.setFont(StudioTheme.FONT_BODY_BOLD);
        tfText.setLineWrap(true);
        tfText.setWrapStyleWord(true);
        tfText.setBorder(new EmptyBorder(6, 10, 6, 10));
        JScrollPane textScroll = new JScrollPane(tfText);
        textScroll.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false));
        textScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        textScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 74));

        JComboBox<String> cmbFont = StudioTheme.createFontComboBox();
        ColorPickerField pickTextCol = new ColorPickerField(isEdit && editing.textSpec.textColor != null ? editing.textSpec.textColor : Color.WHITE);
        ColorPickerField pickGradCol = new ColorPickerField(isEdit && editing.textSpec.gradEndColor != null ? editing.textSpec.gradEndColor : new Color(38, 128, 235));
        StudioToggle chkGrad = new StudioToggle("Gradient text fill", isEdit && editing.textSpec.gradient);
        ColorPickerField pickOutCol = new ColorPickerField(isEdit && editing.textSpec.outlineColor != null ? editing.textSpec.outlineColor : Color.BLACK);
        JSlider slSize = StudioTheme.createSlider(40, 220, isEdit ? editing.textSpec.fontSize : 110);
        JSlider slOutline = StudioTheme.createSlider(0, 24, isEdit ? editing.textSpec.outlinePx : 10);
        StudioToggle chkBold = new StudioToggle("Bold", isEdit ? editing.textSpec.bold : true);
        StudioToggle chkItalic = new StudioToggle("Italic", isEdit && editing.textSpec.italic);
        if (isEdit && editing.textSpec.fontFamily != null) {
            cmbFont.setSelectedItem(editing.textSpec.fontFamily);
        }

        java.util.function.Supplier<BufferedImage> renderText = () -> {
            String rawTxt = tfText.getText() == null || tfText.getText().isBlank() ? "TEXT" : tfText.getText();
            String[] lines = rawTxt.split("\\r?\\n");
            int style = (chkBold.isSelected() ? Font.BOLD : 0) | (chkItalic.isSelected() ? Font.ITALIC : 0);
            int fSize = slSize.getValue();
            int outline = slOutline.getValue();
            Font fnt = new Font((String) cmbFont.getSelectedItem(), style, fSize);
            BufferedImage probe = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
            Graphics2D pg = probe.createGraphics();
            pg.setFont(fnt);
            FontMetrics fm = pg.getFontMetrics();
            int maxW = 40;
            for (String ln : lines) {
                String safe = ln.isEmpty() ? " " : ln;
                maxW = Math.max(maxW, fm.stringWidth(safe));
            }
            int lineH = fm.getAscent() + fm.getDescent();
            int lineGap = Math.max(6, fSize / 6);
            int totalH = Math.max(40, lineH * lines.length + lineGap * (lines.length - 1));
            pg.dispose();
            int pad = outline + 18;
            BufferedImage img = new BufferedImage(maxW + pad * 2, totalH + pad * 2, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = img.createGraphics();
            StudioTheme.enableAA(g2);
            g2.setFont(fnt);
            java.awt.geom.Area combined = new java.awt.geom.Area();
            for (int i = 0; i < lines.length; i++) {
                String safe = lines[i].isEmpty() ? " " : lines[i];
                int lw = fm.stringWidth(safe);
                double lx = pad + (maxW - lw) / 2.0;
                double ly = pad + fm.getAscent() + i * (lineH + lineGap);
                java.awt.font.TextLayout tl = new java.awt.font.TextLayout(safe, fnt, g2.getFontRenderContext());
                combined.add(new java.awt.geom.Area(tl.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(lx, ly))));
            }
            if (outline > 0) {
                g2.setColor(pickOutCol.getColor());
                g2.setStroke(new BasicStroke(outline * 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(combined);
            }
            if (chkGrad.isSelected()) {
                g2.setPaint(new GradientPaint(pad, pad, pickTextCol.getColor(), pad + maxW, pad + totalH, pickGradCol.getColor()));
            } else {
                g2.setColor(pickTextCol.getColor());
            }
            g2.fill(combined);
            g2.dispose();
            return img;
        };

        JPanel previewBox = createPreviewBox("TEXT STICKER PREVIEW", renderText);
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(282, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 14, 12, 14)));
        controls.add(textScroll);
        controls.add(Box.createVerticalStrut(10));
        controls.add(StudioTheme.formRow("Font", cmbFont));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Text Color", pickTextCol));
        controls.add(Box.createVerticalStrut(4));
        chkGrad.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(chkGrad);
        controls.add(Box.createVerticalStrut(4));
        controls.add(StudioTheme.formRow("Gradient End", pickGradCol));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Outline Color", pickOutCol));
        controls.add(Box.createVerticalStrut(8));
        controls.add(sliderRow("Font Size", slSize, v -> v + " px"));
        controls.add(Box.createVerticalStrut(6));
        controls.add(sliderRow("Outline", slOutline, v -> v + " px"));
        controls.add(Box.createVerticalStrut(6));
        chkBold.setAlignmentX(Component.LEFT_ALIGNMENT);
        chkItalic.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(chkBold);
        controls.add(chkItalic);

        Runnable upd = previewBox::repaint;
        tfText.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { upd.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { upd.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { upd.run(); }
        });
        cmbFont.addActionListener(e -> upd.run());
        pickTextCol.addChangeListener(upd);
        pickGradCol.addChangeListener(upd);
        chkGrad.addActionListener(e -> upd.run());
        pickOutCol.addChangeListener(upd);
        slSize.addChangeListener(e -> upd.run());
        slOutline.addChangeListener(e -> upd.run());
        chkBold.addActionListener(e -> upd.run());
        chkItalic.addActionListener(e -> upd.run());

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton add = new StudioButton(isEdit ? "Save Changes" : "Add to Sheet", IconKind.PLUS, ButtonVariant.PRIMARY);
        add.addActionListener(e -> {
            pushUndo();
            BufferedImage created = renderText.get();
            TextSpec spec = new TextSpec();
            spec.text = tfText.getText();
            spec.fontFamily = (String) cmbFont.getSelectedItem();
            spec.textColor = pickTextCol.getColor();
            spec.gradEndColor = pickGradCol.getColor();
            spec.gradient = chkGrad.isSelected();
            spec.outlineColor = pickOutCol.getColor();
            spec.fontSize = slSize.getValue();
            spec.outlinePx = slOutline.getValue();
            spec.bold = chkBold.isSelected();
            spec.italic = chkItalic.isSelected();

            String nm = tfText.getText().trim();
            String fileName = (nm.isEmpty() ? "Text" : nm.substring(0, Math.min(18, nm.length()))) + ".png";
            if (isEdit) {
                editing.name = fileName;
                editing.originalImg = created;
                editing.img = created;
                editing.textSpec = spec;
                markDirty();
                manualPlacements.clear();
                renderPhotosList();
                runProcessing();
                setStatus("Updated text sticker: " + editing.name, StudioTheme.SUCCESS);
            } else {
                PhotoItem item = new PhotoItem();
                item.name = fileName;
                item.originalImg = created;
                item.img = created;
                item.textSpec = spec;
                loadedPhotos.add(item);
                markDirty();
                manualPlacements.clear();
                renderPhotosList();
                runProcessing();
                setStatus("Added text sticker: " + item.name, StudioTheme.SUCCESS);
            }
            dlg.dispose();
        });
        foot.add(cancel);
        foot.add(add);

        JScrollPane controlsScroll = new JScrollPane(controls);
        controlsScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));
        controlsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        controlsScroll.getVerticalScrollBar().setUnitIncrement(14);
        controlsScroll.setPreferredSize(new Dimension(314, 0));
        controlsScroll.getViewport().setBackground(StudioTheme.BG_PANEL);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewBox, BorderLayout.CENTER);
        dlg.add(controlsScroll, BorderLayout.EAST);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── Custom Shape Studio (Rectangle, Square, Circle, Triangle, Custom) ─
    private void openShapeCropDialog() {
        openShapeCropDialog(null);
    }

    private void openShapeCropDialog(PhotoItem editing) {
        boolean isEdit = editing != null && editing.shapeSpec != null;
        ShapeSpec initSpec = isEdit ? editing.shapeSpec : null;
        JDialog dlg = new JDialog(this, isEdit ? "Edit Custom Shape" : "Custom Shape Studio", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(860, 620);

        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel t = new JLabel(isEdit ? "Edit Custom Shape" : "Custom Shape Studio");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);

        List<String> photoOptions = new ArrayList<>();
        photoOptions.add("(Solid Shape Sticker)");
        final boolean hasOriginalEditSrc = isEdit && initSpec.sourceImg != null;
        if (hasOriginalEditSrc) {
            photoOptions.add("(Current Shape Photo)");
        }
        for (PhotoItem pi : loadedPhotos) {
            if (pi != editing) photoOptions.add(pi.name);
        }
        String defaultPhoto = hasOriginalEditSrc
                ? "(Current Shape Photo)"
                : ((isEdit || loadedPhotos.isEmpty()) ? "(Solid Shape Sticker)" : loadedPhotos.get(0).name);
        JComboBox<String> cmbPhoto = StudioTheme.createComboBox(
                photoOptions.toArray(new String[0]), defaultPhoto);
        cmbPhoto.setPreferredSize(new Dimension(210, 28));
        hdr.add(t, BorderLayout.WEST);
        hdr.add(cmbPhoto, BorderLayout.EAST);

        String[] shapes = {
                "Circle", "Oval", "Square", "Rectangle", "Rounded Rectangle",
                "Triangle", "Diamond", "Pentagon", "Hexagon", "Octagon",
                "Star", "Heart", "Custom Polygon"
        };
        JComboBox<String> cmbShape = StudioTheme.createComboBox(shapes,
                isEdit && initSpec.shapeKind != null ? initSpec.shapeKind : "Rectangle");
        ColorPickerField pickFillCol = new ColorPickerField(
                isEdit && initSpec.fillColor != null ? initSpec.fillColor : StudioTheme.ACCENT);
        ColorPickerField pickBorderCol = new ColorPickerField(
                isEdit && initSpec.borderColor != null ? initSpec.borderColor : Color.WHITE);
        JSlider slBorder = StudioTheme.createSlider(0, 24, isEdit ? initSpec.borderPx : 8);
        JSlider slWidthPct = StudioTheme.createSlider(35, 100, isEdit ? initSpec.wPct : 100);
        JSlider slHeightPct = StudioTheme.createSlider(35, 100, isEdit ? initSpec.hPct : 68);
        JSlider slCorner = StudioTheme.createSlider(0, 50, isEdit ? initSpec.cornerPct : 12);
        JSlider slSides = StudioTheme.createSlider(3, 12, isEdit ? initSpec.sides : 5);
        JSlider slRotate = StudioTheme.createSlider(0, 360, isEdit ? initSpec.rotDeg : 0);
        JSlider slImgZoom = StudioTheme.createSlider(50, 250, isEdit ? initSpec.zoomPct : 100);

        String[] fillModes = { "Whole Shape (Filled)", "Border Only (Outline)", "Photo Only (No Fill)" };
        JComboBox<String> cmbFillMode = StudioTheme.createComboBox(fillModes,
                isEdit && initSpec.fillModeIdx >= 0 && initSpec.fillModeIdx < fillModes.length
                        ? fillModes[initSpec.fillModeIdx] : "Whole Shape (Filled)");

        // Optional text inside shape controls
        JTextArea tfShapeText = new JTextArea(isEdit && initSpec.text != null ? initSpec.text : "", 2, 18);
        tfShapeText.setBackground(StudioTheme.BG_INPUT);
        tfShapeText.setForeground(StudioTheme.TEXT_PRIMARY);
        tfShapeText.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfShapeText.setFont(StudioTheme.FONT_BODY_BOLD);
        tfShapeText.setLineWrap(true);
        tfShapeText.setWrapStyleWord(true);
        tfShapeText.setBorder(new EmptyBorder(5, 8, 5, 8));
        JScrollPane shapeTextScroll = new JScrollPane(tfShapeText);
        shapeTextScroll.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false));
        shapeTextScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        shapeTextScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

        JComboBox<String> cmbTextFont = StudioTheme.createFontComboBox();
        if (isEdit && initSpec.textFont != null && !initSpec.textFont.isBlank()) {
            cmbTextFont.setSelectedItem(initSpec.textFont);
        }
        ColorPickerField pickTxtCol = new ColorPickerField(
                isEdit && initSpec.textColor != null ? initSpec.textColor : Color.WHITE);
        ColorPickerField pickTxtOutCol = new ColorPickerField(
                isEdit && initSpec.textOutlineColor != null ? initSpec.textOutlineColor : Color.BLACK);
        int initTxtSize = isEdit && initSpec.textSize > 0 ? Math.max(18, Math.min(140, initSpec.textSize)) : 54;
        JSlider slTxtSize = StudioTheme.createSlider(18, 140, initTxtSize);
        int initTxtOut = isEdit ? Math.max(0, Math.min(18, initSpec.textOutlinePx)) : 4;
        JSlider slTxtOut = StudioTheme.createSlider(0, 18, initTxtOut);
        int initTxtY = isEdit ? Math.max(-40, Math.min(40, initSpec.textOffsetYPct)) : 0;
        JSlider slTxtY = StudioTheme.createSlider(-40, 40, initTxtY);

        // Normalized pan offsets (-1.0 .. +1.0) so preview drag maps 1:1 to full-res export
        final double[] imgPan = { isEdit ? initSpec.panX : 0.0, isEdit ? initSpec.panY : 0.0 };

        java.util.function.Supplier<BufferedImage> resolveFullSrc = () -> {
            String sel = String.valueOf(cmbPhoto.getSelectedItem());
            if ("(Solid Shape Sticker)".equals(sel)) return null;
            if ("(Current Shape Photo)".equals(sel) && hasOriginalEditSrc) return initSpec.sourceImg;
            for (PhotoItem pi : loadedPhotos) {
                if (pi != editing && pi.name.equals(sel)) return pi.img;
            }
            return null;
        };

        java.util.function.Function<BufferedImage, BufferedImage> renderShapeImg = src -> {
            int base = (src != null) ? Math.max(240, Math.min(src.getWidth(), src.getHeight())) : 520;
            String mode = String.valueOf(cmbFillMode.getSelectedItem());
            boolean borderOnly = "Border Only (Outline)".equals(mode);
            boolean fillSolid = "Whole Shape (Filled)".equals(mode);
            int bw = borderOnly ? Math.max(2, slBorder.getValue()) : slBorder.getValue();
            int pad = bw + 8;
            double sw = base * (slWidthPct.getValue() / 100.0);
            double sh = base * (slHeightPct.getValue() / 100.0);
            String kind = String.valueOf(cmbShape.getSelectedItem());
            if ("Square".equals(kind) || "Circle".equals(kind)) {
                double m = Math.min(sw, sh);
                sw = m;
                sh = m;
            }
            java.awt.Shape rawSh = buildCustomStickerShape(kind, 0, 0, sw, sh,
                    slCorner.getValue() / 100.0, slSides.getValue());
            double rotRad = Math.toRadians(slRotate.getValue());
            java.awt.geom.AffineTransform tx = java.awt.geom.AffineTransform.getRotateInstance(rotRad, sw / 2.0, sh / 2.0);
            java.awt.Shape rotSh = tx.createTransformedShape(rawSh);
            java.awt.geom.Rectangle2D bb = rotSh.getBounds2D();
            java.awt.Shape finalSh = java.awt.geom.AffineTransform
                    .getTranslateInstance(pad - bb.getX(), pad - bb.getY())
                    .createTransformedShape(rotSh);

            int outW = Math.max(40, (int) Math.ceil(bb.getWidth() + pad * 2));
            int outH = Math.max(40, (int) Math.ceil(bb.getHeight() + pad * 2));
            BufferedImage out = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = out.createGraphics();
            StudioTheme.enableAA(g2);

            Color fill = pickFillCol.getColor();
            if (fillSolid && fill != null) {
                g2.setColor(fill);
                g2.fill(finalSh);
            }
            if (!borderOnly && src != null) {
                Shape oldClip = g2.getClip();
                g2.setClip(finalSh);
                double zoom = slImgZoom.getValue() / 100.0;
                double fit = Math.max(outW / (double) Math.max(1, src.getWidth()),
                        outH / (double) Math.max(1, src.getHeight())) * zoom;
                int dw = Math.max(1, (int) Math.round(src.getWidth() * fit));
                int dh = Math.max(1, (int) Math.round(src.getHeight() * fit));
                int dx = (outW - dw) / 2 + (int) Math.round(imgPan[0] * outW * 0.5);
                int dy = (outH - dh) / 2 + (int) Math.round(imgPan[1] * outH * 0.5);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g2.drawImage(src, dx, dy, dw, dh, null);
                g2.setClip(oldClip);
            }
            Color bc = pickBorderCol.getColor();
            if (bc != null && bw > 0) {
                g2.setColor(bc);
                g2.setStroke(new BasicStroke(bw, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(finalSh);
            }
            // Optional multi-line text rendered cleanly inside shape bounds
            String innerTxt = tfShapeText.getText();
            if (innerTxt != null && !innerTxt.isBlank()) {
                double textScale = base / 520.0;
                int fSize = Math.max(12, (int) Math.round(slTxtSize.getValue() * textScale));
                float outStroke = (float) (slTxtOut.getValue() * textScale * 2.0);
                String fam = String.valueOf(cmbTextFont.getSelectedItem());
                Font fnt = new Font(fam, Font.BOLD, fSize);
                String[] lines = innerTxt.split("\\r?\\n");
                g2.setFont(fnt);
                FontMetrics fm = g2.getFontMetrics();
                int lineH = fm.getAscent() + fm.getDescent();
                int lineGap = Math.max(4, fSize / 6);
                int totalH = lineH * lines.length + lineGap * Math.max(0, lines.length - 1);
                java.awt.geom.Rectangle2D sBounds = finalSh.getBounds2D();
                double centerX = sBounds.getCenterX();
                double centerY = sBounds.getCenterY() + (slTxtY.getValue() / 100.0) * sBounds.getHeight();
                double topY = centerY - totalH / 2.0 + fm.getAscent();

                java.awt.geom.Area txtArea = new java.awt.geom.Area();
                for (int i = 0; i < lines.length; i++) {
                    String safe = lines[i].isEmpty() ? " " : lines[i];
                    int lw = fm.stringWidth(safe);
                    double lx = centerX - lw / 2.0;
                    double ly = topY + i * (lineH + lineGap);
                    java.awt.font.TextLayout tl = new java.awt.font.TextLayout(safe, fnt, g2.getFontRenderContext());
                    txtArea.add(new java.awt.geom.Area(tl.getOutline(
                            java.awt.geom.AffineTransform.getTranslateInstance(lx, ly))));
                }
                Shape prevClip = g2.getClip();
                g2.setClip(finalSh);
                if (outStroke > 0f && pickTxtOutCol.getColor() != null) {
                    g2.setColor(pickTxtOutCol.getColor());
                    g2.setStroke(new BasicStroke(outStroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(txtArea);
                }
                g2.setColor(pickTxtCol.getColor() != null ? pickTxtCol.getColor() : Color.WHITE);
                g2.fill(txtArea);
                g2.setClip(prevClip);
            }
            g2.dispose();
            return out;
        };

        JPanel previewBox = createPreviewBox("LIVE PREVIEW · DRAG TO MOVE IMAGE", () -> {
            BufferedImage raw = resolveFullSrc.get();
            BufferedImage src = raw != null ? scaleForPreview(raw, 360) : null;
            return renderShapeImg.apply(src);
        });
        previewBox.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));

        // Interactive drag-to-pan + scroll-to-zoom + double-click reset inside preview
        final Point[] dragStart = { null };
        final double[] panStart = { 0.0, 0.0 };
        java.awt.event.MouseAdapter panAdapter = new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    imgPan[0] = 0.0;
                    imgPan[1] = 0.0;
                    slImgZoom.setValue(100);
                    previewBox.repaint();
                    return;
                }
                dragStart[0] = e.getPoint();
                panStart[0] = imgPan[0];
                panStart[1] = imgPan[1];
            }
            @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                if (dragStart[0] == null) return;
                double scale = Math.max(120.0, Math.min(previewBox.getWidth(), previewBox.getHeight()) * 0.45);
                imgPan[0] = Math.max(-1.5, Math.min(1.5, panStart[0] + (e.getX() - dragStart[0].x) / scale));
                imgPan[1] = Math.max(-1.5, Math.min(1.5, panStart[1] + (e.getY() - dragStart[0].y) / scale));
                previewBox.repaint();
            }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                dragStart[0] = null;
            }
        };
        previewBox.addMouseListener(panAdapter);
        previewBox.addMouseMotionListener(panAdapter);
        previewBox.addMouseWheelListener(e -> {
            int next = slImgZoom.getValue() - e.getWheelRotation() * 10;
            slImgZoom.setValue(Math.max(50, Math.min(250, next)));
        });

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(296, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 14, 14, 14)));
        controls.add(StudioTheme.formRow("Shape", cmbShape));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Style", cmbFillMode));
        controls.add(Box.createVerticalStrut(8));
        controls.add(StudioTheme.formRow("Fill Color", pickFillCol));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Border Color", pickBorderCol));
        controls.add(Box.createVerticalStrut(8));
        controls.add(sliderRow("Border Width", slBorder, v -> v + " px"));
        controls.add(sliderRow("Image Zoom", slImgZoom, v -> v + "%"));
        controls.add(sliderRow("Width Ratio", slWidthPct, v -> v + "%"));
        controls.add(sliderRow("Height Ratio", slHeightPct, v -> v + "%"));
        controls.add(sliderRow("Corner Radius", slCorner, v -> v + "%"));
        controls.add(sliderRow("Sides / Points", slSides, String::valueOf));
        controls.add(sliderRow("Rotate", slRotate, v -> v + "°"));
        controls.add(Box.createVerticalStrut(10));
        JLabel txtHdr = new JLabel("TEXT INSIDE SHAPE (OPTIONAL)");
        txtHdr.setFont(StudioTheme.FONT_MICRO);
        txtHdr.setForeground(StudioTheme.ACCENT_HOVER);
        txtHdr.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(txtHdr);
        controls.add(Box.createVerticalStrut(4));
        controls.add(shapeTextScroll);
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Text Font", cmbTextFont));
        controls.add(Box.createVerticalStrut(4));
        controls.add(StudioTheme.formRow("Text Color", pickTxtCol));
        controls.add(Box.createVerticalStrut(4));
        controls.add(StudioTheme.formRow("Text Outline", pickTxtOutCol));
        controls.add(Box.createVerticalStrut(4));
        controls.add(sliderRow("Text Size", slTxtSize, v -> v + " px"));
        controls.add(sliderRow("Outline Width", slTxtOut, v -> v + " px"));
        controls.add(sliderRow("Vertical Pos", slTxtY, v -> (v > 0 ? "+" : "") + v + "%"));
        controls.add(Box.createVerticalStrut(6));
        StudioButton btnResetPan = new StudioButton("Reset Image Position", IconKind.UNDO, ButtonVariant.SECONDARY);
        btnResetPan.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnResetPan.setAlignmentX(Component.LEFT_ALIGNMENT);
        btnResetPan.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        btnResetPan.addActionListener(e -> {
            imgPan[0] = 0.0;
            imgPan[1] = 0.0;
            slImgZoom.setValue(100);
            previewBox.repaint();
        });
        controls.add(btnResetPan);
        controls.add(Box.createVerticalStrut(6));
        JLabel tip = new JLabel("<html>Drag preview to move image · Scroll to zoom.<br/>Pick <b>Border Only</b> for hollow outline shapes.</html>");
        tip.setFont(StudioTheme.FONT_MICRO);
        tip.setForeground(StudioTheme.TEXT_MUTED);
        tip.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(tip);
        controls.add(Box.createVerticalGlue());

        Runnable syncPresetDims = () -> {
            String kind = String.valueOf(cmbShape.getSelectedItem());
            if ("Rectangle".equals(kind) || "Rounded Rectangle".equals(kind)) {
                slHeightPct.setValue(68);
                slWidthPct.setValue(100);
            } else if ("Oval".equals(kind)) {
                slHeightPct.setValue(65);
                slWidthPct.setValue(100);
            } else if ("Square".equals(kind) || "Circle".equals(kind)) {
                slWidthPct.setValue(100);
                slHeightPct.setValue(100);
            }
            previewBox.repaint();
        };

        // Snapshot-based Undo stack inside Custom Shape Studio
        record ShapeState(int shapeIdx, int modeIdx, int border, int zoom, int wPct, int hPct,
                          int corner, int sides, int rot, double panX, double panY, Color fill, Color borderCol,
                          String text, String textFont, Color textColor, Color textOutColor,
                          int textSize, int textOutPx, int textY) {}
        Deque<ShapeState> shapeUndo = new ArrayDeque<>();
        boolean[] restoringState = { false };
        StudioButton btnShapeUndo = new StudioButton("Undo", IconKind.UNDO, ButtonVariant.SECONDARY);
        btnShapeUndo.setToolTipText("Undo last change inside Shape Studio (Ctrl+Z)");
        btnShapeUndo.setEnabled(false);

        java.util.function.Supplier<ShapeState> captureState = () -> new ShapeState(
                cmbShape.getSelectedIndex(), cmbFillMode.getSelectedIndex(),
                slBorder.getValue(), slImgZoom.getValue(), slWidthPct.getValue(), slHeightPct.getValue(),
                slCorner.getValue(), slSides.getValue(), slRotate.getValue(),
                imgPan[0], imgPan[1], pickFillCol.getColor(), pickBorderCol.getColor(),
                tfShapeText.getText(), String.valueOf(cmbTextFont.getSelectedItem()),
                pickTxtCol.getColor(), pickTxtOutCol.getColor(),
                slTxtSize.getValue(), slTxtOut.getValue(), slTxtY.getValue());

        ShapeState[] lastCommitted = { captureState.get() };
        Runnable commitUndoSnapshot = () -> {
            if (restoringState[0]) return;
            ShapeState cur = captureState.get();
            if (!cur.equals(lastCommitted[0])) {
                shapeUndo.push(lastCommitted[0]);
                if (shapeUndo.size() > 40) shapeUndo.removeLast();
                lastCommitted[0] = cur;
                btnShapeUndo.setEnabled(!shapeUndo.isEmpty());
            }
        };

        Runnable doShapeUndo = () -> {
            if (shapeUndo.isEmpty()) return;
            restoringState[0] = true;
            try {
                ShapeState st = shapeUndo.pop();
                cmbShape.setSelectedIndex(st.shapeIdx());
                cmbFillMode.setSelectedIndex(st.modeIdx());
                slBorder.setValue(st.border());
                slImgZoom.setValue(st.zoom());
                slWidthPct.setValue(st.wPct());
                slHeightPct.setValue(st.hPct());
                slCorner.setValue(st.corner());
                slSides.setValue(st.sides());
                slRotate.setValue(st.rot());
                imgPan[0] = st.panX();
                imgPan[1] = st.panY();
                if (st.fill() != null) pickFillCol.setColor(st.fill());
                if (st.borderCol() != null) pickBorderCol.setColor(st.borderCol());
                tfShapeText.setText(st.text() != null ? st.text() : "");
                if (st.textFont() != null) cmbTextFont.setSelectedItem(st.textFont());
                if (st.textColor() != null) pickTxtCol.setColor(st.textColor());
                if (st.textOutColor() != null) pickTxtOutCol.setColor(st.textOutColor());
                slTxtSize.setValue(st.textSize());
                slTxtOut.setValue(st.textOutPx());
                slTxtY.setValue(st.textY());
                lastCommitted[0] = st;
                btnShapeUndo.setEnabled(!shapeUndo.isEmpty());
                previewBox.repaint();
            } finally {
                restoringState[0] = false;
            }
        };
        btnShapeUndo.addActionListener(e -> doShapeUndo.run());
        dlg.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, InputEvent.CTRL_DOWN_MASK), "shapeUndo");
        dlg.getRootPane().getActionMap().put("shapeUndo", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { doShapeUndo.run(); }
        });

        cmbPhoto.addActionListener(e -> {
            imgPan[0] = 0.0;
            imgPan[1] = 0.0;
            slImgZoom.setValue(100);
            commitUndoSnapshot.run();
            previewBox.repaint();
        });
        cmbShape.addActionListener(e -> { syncPresetDims.run(); commitUndoSnapshot.run(); });
        cmbFillMode.addActionListener(e -> { commitUndoSnapshot.run(); previewBox.repaint(); });
        pickFillCol.addChangeListener(() -> { commitUndoSnapshot.run(); previewBox.repaint(); });
        pickBorderCol.addChangeListener(() -> { commitUndoSnapshot.run(); previewBox.repaint(); });
        tfShapeText.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { previewBox.repaint(); }
        });
        tfShapeText.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { commitUndoSnapshot.run(); }
        });
        cmbTextFont.addActionListener(e -> { commitUndoSnapshot.run(); previewBox.repaint(); });
        pickTxtCol.addChangeListener(() -> { commitUndoSnapshot.run(); previewBox.repaint(); });
        pickTxtOutCol.addChangeListener(() -> { commitUndoSnapshot.run(); previewBox.repaint(); });
        for (JSlider sl : new JSlider[]{slBorder, slImgZoom, slWidthPct, slHeightPct, slCorner, slSides, slRotate, slTxtSize, slTxtOut, slTxtY}) {
            sl.addChangeListener(e -> {
                previewBox.repaint();
                if (!sl.getValueIsAdjusting()) commitUndoSnapshot.run();
            });
        }
        previewBox.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                commitUndoSnapshot.run();
            }
        });

        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER));
        java.util.function.Function<BufferedImage, ShapeSpec> buildShapeSpec = srcImg -> {
            ShapeSpec sp = new ShapeSpec();
            sp.shapeKind = String.valueOf(cmbShape.getSelectedItem());
            sp.fillModeIdx = cmbFillMode.getSelectedIndex();
            sp.fillColor = pickFillCol.getColor();
            sp.borderColor = pickBorderCol.getColor();
            sp.borderPx = slBorder.getValue();
            sp.zoomPct = slImgZoom.getValue();
            sp.wPct = slWidthPct.getValue();
            sp.hPct = slHeightPct.getValue();
            sp.cornerPct = slCorner.getValue();
            sp.sides = slSides.getValue();
            sp.rotDeg = slRotate.getValue();
            sp.panX = imgPan[0];
            sp.panY = imgPan[1];
            sp.sourceImg = srcImg;
            sp.text = tfShapeText.getText();
            sp.textFont = String.valueOf(cmbTextFont.getSelectedItem());
            sp.textColor = pickTxtCol.getColor();
            sp.textOutlineColor = pickTxtOutCol.getColor();
            sp.textSize = slTxtSize.getValue();
            sp.textOutlinePx = slTxtOut.getValue();
            sp.textOffsetYPct = slTxtY.getValue();
            return sp;
        };

        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        cancel.addActionListener(e -> dlg.dispose());
        StudioButton addNew = new StudioButton(isEdit ? "Save Changes" : "Add as New Sticker", IconKind.PLUS, ButtonVariant.PRIMARY);
        addNew.addActionListener(e -> {
            BufferedImage src = resolveFullSrc.get();
            BufferedImage out = renderShapeImg.apply(src);
            ShapeSpec spec = buildShapeSpec.apply(src);
            String slug = String.valueOf(cmbShape.getSelectedItem()).toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "_");
            if (isEdit) {
                pushUndo();
                editing.name = "shape_" + slug + ".png";
                editing.originalImg = out;
                editing.img = out;
                editing.shapeSpec = spec;
                markDirty();
                manualPlacements.clear();
                renderPhotosList();
                runProcessing();
                setStatus("Updated " + cmbShape.getSelectedItem() + " sticker", StudioTheme.SUCCESS);
            } else {
                pushUndo();
                PhotoItem item = new PhotoItem();
                item.name = "shape_" + slug + ".png";
                item.originalImg = out;
                item.img = out;
                item.shapeSpec = spec;
                loadedPhotos.add(item);
                markDirty();
                manualPlacements.clear();
                renderPhotosList();
                runProcessing();
                setStatus("Added custom " + cmbShape.getSelectedItem() + " sticker", StudioTheme.SUCCESS);
            }
            dlg.dispose();
        });
        StudioButton apply = new StudioButton("Crop Selected Photo", IconKind.FILL, ButtonVariant.SECONDARY);
        apply.setVisible(!isEdit);
        apply.addActionListener(e -> {
            String sel = String.valueOf(cmbPhoto.getSelectedItem());
            PhotoItem target = null;
            for (PhotoItem pi : loadedPhotos) {
                if (pi != editing && pi.name.equals(sel)) { target = pi; break; }
            }
            if (target == null) {
                JOptionPane.showMessageDialog(dlg, "Select a loaded photo at the top to crop, or click 'Add as New Sticker'.",
                        "No Photo Selected", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            pushUndo();
            BufferedImage origSrc = target.shapeSpec != null && target.shapeSpec.sourceImg != null
                    ? target.shapeSpec.sourceImg : target.img;
            target.img = renderShapeImg.apply(origSrc);
            target.shapeSpec = buildShapeSpec.apply(origSrc);
            markDirty();
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Applied " + cmbShape.getSelectedItem() + " shape to " + target.name, StudioTheme.SUCCESS);
            dlg.dispose();
        });
        foot.add(btnShapeUndo);
        foot.add(cancel);
        foot.add(apply);
        foot.add(addNew);

        JScrollPane controlsScroll = new JScrollPane(controls);
        controlsScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));
        controlsScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        controlsScroll.getVerticalScrollBar().setUnitIncrement(14);
        controlsScroll.setPreferredSize(new Dimension(314, 0));
        controlsScroll.getViewport().setBackground(StudioTheme.BG_PANEL);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewBox, BorderLayout.CENTER);
        dlg.add(controlsScroll, BorderLayout.EAST);
        dlg.add(foot, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private java.awt.Shape buildCustomStickerShape(
            String name, double x, double y, double w, double h, double cornerFrac, int sides) {
        double cx = x + w / 2.0, cy = y + h / 2.0;
        double rx = w / 2.0, ry = h / 2.0;
        return switch (name) {
            case "Circle", "Oval" -> new java.awt.geom.Ellipse2D.Double(x, y, w, h);
            case "Square", "Rectangle" -> new java.awt.geom.Rectangle2D.Double(x, y, w, h);
            case "Rounded Rectangle", "Rounded Square" -> {
                double arc = Math.min(w, h) * Math.max(0.0, Math.min(0.5, cornerFrac));
                yield new RoundRectangle2D.Double(x, y, w, h, arc, arc);
            }
            case "Triangle" -> buildRegularPoly(cx, cy, rx, ry, 3, -90);
            case "Diamond" -> buildRegularPoly(cx, cy, rx, ry, 4, -90);
            case "Pentagon" -> buildRegularPoly(cx, cy, rx, ry, 5, -90);
            case "Hexagon" -> buildRegularPoly(cx, cy, rx, ry, 6, -30);
            case "Octagon" -> buildRegularPoly(cx, cy, rx, ry, 8, -22.5);
            case "Custom Polygon" -> buildRegularPoly(cx, cy, rx, ry, Math.max(3, Math.min(12, sides)), -90);
            case "Star", "Star (5-pt)" -> {
                int pts = Math.max(3, Math.min(12, sides));
                java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double();
                double innerScale = 0.45;
                for (int i = 0; i < pts * 2; i++) {
                    double f = (i % 2 == 0) ? 1.0 : innerScale;
                    double a = Math.toRadians(i * (180.0 / pts) - 90);
                    double px = cx + rx * f * Math.cos(a);
                    double py = cy + ry * f * Math.sin(a);
                    if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
                }
                p.closePath();
                yield p;
            }
            case "Heart" -> {
                java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double();
                p.moveTo(x + w * 0.50, y + h * 0.90);
                p.curveTo(x + w * 0.12, y + h * 0.64, x + w * 0.04, y + h * 0.28, x + w * 0.26, y + h * 0.16);
                p.curveTo(x + w * 0.40, y + h * 0.08, x + w * 0.50, y + h * 0.20, x + w * 0.50, y + h * 0.30);
                p.curveTo(x + w * 0.50, y + h * 0.20, x + w * 0.60, y + h * 0.08, x + w * 0.74, y + h * 0.16);
                p.curveTo(x + w * 0.96, y + h * 0.28, x + w * 0.88, y + h * 0.64, x + w * 0.50, y + h * 0.90);
                p.closePath();
                yield p;
            }
            default -> new java.awt.geom.Ellipse2D.Double(x, y, w, h);
        };
    }

    private java.awt.Shape buildRegularPoly(double cx, double cy, double rx, double ry, int sides, double startDeg) {
        java.awt.geom.Path2D p = new java.awt.geom.Path2D.Double();
        for (int i = 0; i < sides; i++) {
            double a = Math.toRadians(i * (360.0 / sides) + startDeg);
            double px = cx + rx * Math.cos(a);
            double py = cy + ry * Math.sin(a);
            if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }

    // ── Sheet Cost & Profit Calculator ───────────────────────────────
    private void openCostCalculator() {
        int totalStickers = Math.max(1, multiPages != null && !multiPages.isEmpty()
                ? multiPages.stream().mapToInt(pg -> pg.placedCount).sum()
                : loadedPhotos.stream().mapToInt(ph -> ph.copies).sum());
        int totalPages = Math.max(1, multiPages != null ? multiPages.size() : 1);

        JDialog dlg = new JDialog(this, "Sheet Cost & Profit Calculator", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 12));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(18, 22, 16, 22));

        JLabel hdr = new JLabel("Sheet Cost & Profit Calculator");
        hdr.setFont(StudioTheme.FONT_TITLE);
        hdr.setForeground(StudioTheme.TEXT_PRIMARY);

        JComboBox<String> cmbCur = StudioTheme.createComboBox(new String[] { "$", "Rs ", "€", "£" }, "$");
        JSpinner spnSheetCost = StudioTheme.createSpinner(2.50, 0.0, 10000.0, 0.25);
        JSpinner spnSellPrice = StudioTheme.createSpinner(1.50, 0.0, 10000.0, 0.25);

        StudioCard res = new StudioCard(5);
        res.setLayout(new GridLayout(5, 2, 10, 6));
        res.setBorder(new EmptyBorder(12, 14, 12, 14));
        JLabel vCount = new JLabel();
        JLabel vCostEach = new JLabel();
        JLabel vTotalCost = new JLabel();
        JLabel vRevenue = new JLabel();
        JLabel vProfit = new JLabel();
        for (JLabel vl : new JLabel[] { vCount, vCostEach, vTotalCost, vRevenue, vProfit }) {
            vl.setFont(StudioTheme.FONT_BODY_BOLD);
            vl.setForeground(StudioTheme.TEXT_PRIMARY);
            vl.setHorizontalAlignment(SwingConstants.RIGHT);
        }
        vProfit.setForeground(StudioTheme.SUCCESS);
        String[] keys = { "Total Stickers / Pages", "Total Sheet Cost", "Cost per Sticker", "Total Revenue", "Net Profit" };
        JLabel[] vals = { vCount, vTotalCost, vCostEach, vRevenue, vProfit };
        for (int i = 0; i < keys.length; i++) {
            JLabel k = new JLabel(keys[i]);
            k.setFont(StudioTheme.FONT_SMALL);
            k.setForeground(StudioTheme.TEXT_SECONDARY);
            res.add(k);
            res.add(vals[i]);
        }

        Runnable calc = () -> {
            String cur = (String) cmbCur.getSelectedItem();
            double sc = ((Number) spnSheetCost.getValue()).doubleValue() * totalPages;
            double sp = ((Number) spnSellPrice.getValue()).doubleValue();
            double rev = sp * totalStickers;
            double prof = rev - sc;
            double pct = rev > 0 ? (prof / rev) * 100.0 : 0.0;
            vCount.setText(totalStickers + " pcs / " + totalPages + " pg");
            vTotalCost.setText(String.format(Locale.US, "%s%.2f", cur, sc));
            vCostEach.setText(String.format(Locale.US, "%s%.3f", cur, sc / totalStickers));
            vRevenue.setText(String.format(Locale.US, "%s%.2f", cur, rev));
            vProfit.setText(String.format(Locale.US, "%s%.2f (%.0f%%)", cur, prof, pct));
            vProfit.setForeground(prof >= 0 ? StudioTheme.SUCCESS : StudioTheme.DANGER);
        };
        calc.run();
        cmbCur.addActionListener(e -> calc.run());
        spnSheetCost.addChangeListener(e -> calc.run());
        spnSellPrice.addChangeListener(e -> calc.run());

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setOpaque(false);
        form.add(StudioTheme.formRow("Currency", cmbCur));
        form.add(Box.createVerticalStrut(6));
        form.add(StudioTheme.formRow("Cost per Sheet (vinyl + ink)", spnSheetCost));
        form.add(Box.createVerticalStrut(6));
        form.add(StudioTheme.formRow("Selling Price per Sticker", spnSellPrice));
        form.add(Box.createVerticalStrut(12));
        form.add(res);

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bot.setOpaque(false);
        StudioButton ok = new StudioButton("Close", null, ButtonVariant.SECONDARY);
        ok.addActionListener(e -> dlg.dispose());
        bot.add(ok);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(form, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.setSize(380, 355);
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── BG Remover Studio (Before / After Preview + Effects) ─────────
    private void openBgRemover() {
        if (!requireProFeature("Background Remover"))
            return;
        if (loadedPhotos.isEmpty()) {
            setStatus("Add a photo first before removing background", StudioTheme.CYAN);
            return;
        }
        JDialog dlg = new JDialog(this, "Background Remover Studio", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(860, 560);

        // Header
        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel title = new JLabel("Background Remover Studio");
        title.setFont(StudioTheme.FONT_TITLE);
        title.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel sub = new JLabel("Remove solid backgrounds, feather edges, and add die-cut sticker effects");
        sub.setFont(StudioTheme.FONT_SMALL);
        sub.setForeground(StudioTheme.TEXT_SECONDARY);
        JPanel ht = new JPanel(new GridLayout(2, 1, 0, 2));
        ht.setOpaque(false);
        ht.add(title);
        ht.add(sub);
        hdr.add(ht, BorderLayout.WEST);

        String[] names = loadedPhotos.stream().map(p -> p.name).toArray(String[]::new);
        JComboBox<String> cmbPhoto = StudioTheme.createComboBox(names, names[0]);
        cmbPhoto.setPreferredSize(new Dimension(200, 28));
        hdr.add(cmbPhoto, BorderLayout.EAST);

        // Preview Area (Before / After)
        BufferedImage[] previewAfter = { null };
        JPanel previewPanel = new JPanel(new GridLayout(1, 2, 12, 0));
        previewPanel.setBackground(StudioTheme.BG_CANVAS);
        previewPanel.setBorder(new EmptyBorder(16, 16, 16, 16));

        JPanel beforeBox = createPreviewBox("ORIGINAL",
                () -> loadedPhotos.get(Math.max(0, cmbPhoto.getSelectedIndex())).img);
        JPanel afterBox = createPreviewBox("RESULT PREVIEW", () -> previewAfter[0] != null ? previewAfter[0]
                : loadedPhotos.get(Math.max(0, cmbPhoto.getSelectedIndex())).img);
        previewPanel.add(beforeBox);
        previewPanel.add(afterBox);

        // Controls Sidebar
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setPreferredSize(new Dimension(276, 0));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 16, 14, 16)));

        JSlider slTol = StudioTheme.createSlider(5, 100, 32);
        JSlider slFeather = StudioTheme.createSlider(0, 4, 1);
        JSlider slOutline = StudioTheme.createSlider(0, 16, 0);
        String[] colorNames = { "White", "Black", "Gold", "Cyan", "Pink", "Red" };
        Color[] colorVals = { Color.WHITE, Color.BLACK, new Color(250, 204, 21), StudioTheme.CYAN,
                new Color(244, 114, 182), new Color(239, 68, 68) };
        JComboBox<String> cmbOutlineColor = StudioTheme.createComboBox(colorNames, "White");
        cmbOutlineColor.setPreferredSize(new Dimension(110, 26));
        StudioToggle chkAlpha = new StudioToggle("Clean stray edge pixels", true);
        StudioToggle chkShadow = new StudioToggle("Add soft drop shadow", false);
        StudioToggle chkAll = new StudioToggle("Apply to all photos", loadedPhotos.size() > 1);

        controls.add(sliderRow("Color Tolerance", slTol, v -> v + ""));
        controls.add(Box.createVerticalStrut(10));
        controls.add(sliderRow("Edge Feather (px)", slFeather, v -> v + " px"));
        controls.add(Box.createVerticalStrut(10));
        controls.add(sliderRow("Sticker Border", slOutline, v -> v == 0 ? "Off" : v + " px"));
        controls.add(Box.createVerticalStrut(6));
        controls.add(StudioTheme.formRow("Border Color", cmbOutlineColor));
        controls.add(Box.createVerticalStrut(12));
        controls.add(StudioTheme.hairline());
        controls.add(Box.createVerticalStrut(10));
        chkAlpha.setAlignmentX(Component.LEFT_ALIGNMENT);
        chkShadow.setAlignmentX(Component.LEFT_ALIGNMENT);
        chkAll.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(chkAlpha);
        controls.add(chkShadow);
        controls.add(Box.createVerticalStrut(6));
        controls.add(chkAll);
        controls.add(Box.createVerticalGlue());

        AtomicInteger gen = new AtomicInteger(0);
        javax.swing.Timer bgDebounce = new javax.swing.Timer(45, null);
        bgDebounce.setRepeats(false);
        Runnable refreshPreview = () -> {
            bgDebounce.stop();
            for (ActionListener al : bgDebounce.getActionListeners()) bgDebounce.removeActionListener(al);
            bgDebounce.addActionListener(evt -> {
                int gId = gen.incrementAndGet();
                int pIdx = Math.max(0, cmbPhoto.getSelectedIndex());
                BufferedImage base = scaleForPreview(loadedPhotos.get(pIdx).img, 720);
                int tol = slTol.getValue();
                int feather = slFeather.getValue();
                int outline = slOutline.getValue();
                Color outCol = colorVals[Math.max(0, cmbOutlineColor.getSelectedIndex())];
                boolean cleanA = chkAlpha.isSelected();
                boolean sh = chkShadow.isSelected();
                new SwingWorker<BufferedImage, Void>() {
                    @Override
                    protected BufferedImage doInBackground() {
                        BufferedImage res = engine.removeBackground(base, tol);
                        if (feather > 0)
                            res = engine.featherAlphaEdges(res, feather);
                        if (cleanA || outline > 0 || sh) {
                            res = engine.applyEffects(res, 1.0, 0, 1.0, 1.0, 0, 0, cleanA, outline, outCol, sh, false);
                        }
                        return res;
                    }

                    @Override
                    protected void done() {
                        if (gId != gen.get())
                            return;
                        try {
                            previewAfter[0] = get();
                            afterBox.repaint();
                        } catch (Exception ignored) {
                        }
                    }
                }.execute();
            });
            bgDebounce.start();
        };

        cmbPhoto.addActionListener(e -> {
            beforeBox.repaint();
            refreshPreview.run();
        });
        slTol.addChangeListener(e -> refreshPreview.run());
        slFeather.addChangeListener(e -> refreshPreview.run());
        slOutline.addChangeListener(e -> refreshPreview.run());
        cmbOutlineColor.addActionListener(e -> refreshPreview.run());
        chkAlpha.addActionListener(e -> refreshPreview.run());
        chkShadow.addActionListener(e -> refreshPreview.run());

        // Footer
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(StudioTheme.BG_SHELL);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 16, 10, 16)));
        StudioButton btnReset = new StudioButton("Reset", null, ButtonVariant.GHOST);
        btnReset.addActionListener(e -> {
            slTol.setValue(32);
            slFeather.setValue(1);
            slOutline.setValue(0);
            chkAlpha.setSelected(true);
            chkShadow.setSelected(false);
            refreshPreview.run();
        });
        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);
        StudioButton btnCancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        btnCancel.addActionListener(e -> dlg.dispose());
        StudioButton btnApply = new StudioButton("Apply Background Removal", IconKind.MAGIC, ButtonVariant.PRIMARY);
        btnApply.addActionListener(e -> {
            pushUndo();
            int tol = slTol.getValue();
            int feather = slFeather.getValue();
            int outline = slOutline.getValue();
            Color outCol = colorVals[Math.max(0, cmbOutlineColor.getSelectedIndex())];
            boolean cleanA = chkAlpha.isSelected();
            boolean sh = chkShadow.isSelected();
            List<PhotoItem> targets = chkAll.isSelected()
                    ? new ArrayList<>(loadedPhotos)
                    : Collections.singletonList(loadedPhotos.get(Math.max(0, cmbPhoto.getSelectedIndex())));
            for (PhotoItem it : targets) {
                BufferedImage res = engine.removeBackground(it.img, tol);
                if (feather > 0)
                    res = engine.featherAlphaEdges(res, feather);
                if (cleanA || outline > 0 || sh) {
                    res = engine.applyEffects(res, 1.0, 0, 1.0, 1.0, 0, 0, cleanA, outline, outCol, sh, false);
                }
                it.img = res;
            }
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Background removed from " + targets.size() + " photo(s)", StudioTheme.SUCCESS);
            dlg.dispose();
        });
        rightBtns.add(btnCancel);
        rightBtns.add(btnApply);
        footer.add(btnReset, BorderLayout.WEST);
        footer.add(rightBtns, BorderLayout.EAST);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewPanel, BorderLayout.CENTER);
        dlg.add(controls, BorderLayout.EAST);
        dlg.add(footer, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        refreshPreview.run();
        dlg.setVisible(true);
    }

    // ── Enhancer & Effects Studio (Presets + Sliders + Live Preview) ─
    private void openEnhancer() {
        if (!requireProFeature("Image Enhancer"))
            return;
        if (loadedPhotos.isEmpty()) {
            setStatus("Add a photo first before enhancing", StudioTheme.CYAN);
            return;
        }
        JDialog dlg = new JDialog(this, "Enhancer & Effects Studio", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 0));
        dlg.setSize(940, 620);

        // Header
        JPanel hdr = new JPanel(new BorderLayout());
        hdr.setBackground(StudioTheme.BG_SHELL);
        hdr.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(12, 18, 12, 18)));
        JLabel title = new JLabel("Enhancer & Effects Studio");
        title.setFont(StudioTheme.FONT_TITLE);
        title.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel sub = new JLabel("Apply presets, upscale, sharpen, color grade, and add sticker FX");
        sub.setFont(StudioTheme.FONT_SMALL);
        sub.setForeground(StudioTheme.TEXT_SECONDARY);
        JPanel ht = new JPanel(new GridLayout(2, 1, 0, 2));
        ht.setOpaque(false);
        ht.add(title);
        ht.add(sub);
        hdr.add(ht, BorderLayout.WEST);

        String[] names = loadedPhotos.stream().map(p -> p.name).toArray(String[]::new);
        JComboBox<String> cmbPhoto = StudioTheme.createComboBox(names, names[0]);
        cmbPhoto.setPreferredSize(new Dimension(200, 28));
        hdr.add(cmbPhoto, BorderLayout.EAST);

        // Preview Area
        BufferedImage[] previewAfter = { null };
        JPanel previewWrap = new JPanel(new BorderLayout(0, 10));
        previewWrap.setBackground(StudioTheme.BG_CANVAS);
        previewWrap.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel beforeBox = createPreviewBox("ORIGINAL",
                () -> loadedPhotos.get(Math.max(0, cmbPhoto.getSelectedIndex())).img);
        JPanel afterBox = createPreviewBox("ENHANCED PREVIEW", () -> previewAfter[0] != null ? previewAfter[0]
                : loadedPhotos.get(Math.max(0, cmbPhoto.getSelectedIndex())).img);
        JPanel previewGrid = new JPanel(new GridLayout(1, 2, 12, 0));
        previewGrid.setOpaque(false);
        previewGrid.add(beforeBox);
        previewGrid.add(afterBox);

        // Preset Bar
        JPanel presetBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        presetBar.setOpaque(false);
        JLabel pLbl = new JLabel("PRESETS");
        pLbl.setFont(StudioTheme.FONT_MICRO);
        pLbl.setForeground(StudioTheme.TEXT_MUTED);
        presetBar.add(pLbl);

        previewWrap.add(presetBar, BorderLayout.NORTH);
        previewWrap.add(previewGrid, BorderLayout.CENTER);

        // Controls Sidebar
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setBackground(StudioTheme.BG_PANEL);
        controls.setBorder(new EmptyBorder(12, 16, 12, 16));

        JComboBox<String> cmbUpscale = StudioTheme
                .createComboBox(new String[] { "1.0× (Original)", "1.5× HD", "2.0× Ultra" }, "2.0× Ultra");
        cmbUpscale.setPreferredSize(new Dimension(126, 26));
        JSlider slBright = StudioTheme.createSlider(-50, 50, 0);
        JSlider slContrast = StudioTheme.createSlider(70, 180, 120);
        JSlider slSat = StudioTheme.createSlider(0, 200, 110);
        JSlider slSharp = StudioTheme.createSlider(0, 100, 50);
        JSlider slWarm = StudioTheme.createSlider(-50, 50, 0);
        JSlider slOutline = StudioTheme.createSlider(0, 16, 0);

        StudioToggle chkAlpha = new StudioToggle("Alpha edge cleanup", true);
        StudioToggle chkShadow = new StudioToggle("Soft drop shadow", false);
        StudioToggle chkInvert = new StudioToggle("Invert colors (negative)", false);
        StudioToggle chkAll = new StudioToggle("Apply to all photos", false);

        controls.add(StudioTheme.formRow("Upscale", cmbUpscale));
        controls.add(Box.createVerticalStrut(8));
        controls.add(sliderRow("Brightness", slBright, v -> (v > 0 ? "+" : "") + v));
        controls.add(Box.createVerticalStrut(7));
        controls.add(sliderRow("Contrast", slContrast, v -> String.format(Locale.US, "%.2f×", v / 100.0)));
        controls.add(Box.createVerticalStrut(7));
        controls.add(sliderRow("Saturation", slSat, v -> v + "%"));
        controls.add(Box.createVerticalStrut(7));
        controls.add(sliderRow("Sharpness", slSharp, v -> v + "%"));
        controls.add(Box.createVerticalStrut(7));
        controls.add(sliderRow("Warmth", slWarm, v -> (v > 0 ? "+" : "") + v));
        controls.add(Box.createVerticalStrut(7));
        controls.add(sliderRow("White Sticker Border", slOutline, v -> v == 0 ? "Off" : v + " px"));
        controls.add(Box.createVerticalStrut(10));
        controls.add(StudioTheme.hairline());
        controls.add(Box.createVerticalStrut(8));
        chkAlpha.setAlignmentX(Component.LEFT_ALIGNMENT);
        chkShadow.setAlignmentX(Component.LEFT_ALIGNMENT);
        chkInvert.setAlignmentX(Component.LEFT_ALIGNMENT);
        chkAll.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(chkAlpha);
        controls.add(chkShadow);
        controls.add(chkInvert);
        controls.add(Box.createVerticalStrut(4));
        controls.add(chkAll);

        JScrollPane ctrlScroll = new JScrollPane(controls);
        StudioTheme.styleScrollPane(ctrlScroll);
        ctrlScroll.setPreferredSize(new Dimension(288, 0));
        ctrlScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER));

        AtomicInteger gen = new AtomicInteger(0);
        javax.swing.Timer fxDebounce = new javax.swing.Timer(45, null);
        fxDebounce.setRepeats(false);
        Runnable refreshPreview = () -> {
            fxDebounce.stop();
            for (ActionListener al : fxDebounce.getActionListeners()) fxDebounce.removeActionListener(al);
            fxDebounce.addActionListener(evt -> {
                int gId = gen.incrementAndGet();
                int pIdx = Math.max(0, cmbPhoto.getSelectedIndex());
                BufferedImage base = scaleForPreview(loadedPhotos.get(pIdx).img, 720);
                int br = slBright.getValue();
                double ct = slContrast.getValue() / 100.0;
                double sat = slSat.getValue() / 100.0;
                int sh = slSharp.getValue();
                int wm = slWarm.getValue();
                int outPx = slOutline.getValue();
                boolean ca = chkAlpha.isSelected();
                boolean ds = chkShadow.isSelected();
                boolean inv = chkInvert.isSelected();
                new SwingWorker<BufferedImage, Void>() {
                    @Override
                    protected BufferedImage doInBackground() {
                        return engine.applyEffects(base, 1.0, br, ct, sat, sh, wm, ca, outPx, ds, inv);
                    }

                    @Override
                    protected void done() {
                        if (gId != gen.get())
                            return;
                        try {
                            previewAfter[0] = get();
                            afterBox.repaint();
                        } catch (Exception ignored) {
                        }
                    }
                }.execute();
            });
            fxDebounce.start();
        };

        // Wire Preset Buttons
        String[][] presets = {
                { "Auto HD", "0", "120", "110", "55", "0", "0", "1", "0" },
                { "Vivid Pop", "8", "128", "155", "45", "6", "0", "1", "0" },
                { "Crisp Lineart", "4", "145", "100", "85", "0", "0", "1", "0" },
                { "Sticker Glow", "6", "120", "130", "45", "0", "8", "1", "1" },
                { "B&W Classic", "0", "132", "0", "50", "0", "0", "1", "0" },
                { "Vintage Warm", "4", "112", "82", "20", "24", "0", "1", "0" }
        };
        for (String[] pr : presets) {
            StudioButton pb = new StudioButton(pr[0], null, ButtonVariant.SECONDARY);
            pb.setFont(StudioTheme.FONT_SMALL_BOLD);
            pb.setMargin(new Insets(0, 8, 0, 8));
            pb.setPreferredSize(new Dimension(pb.getPreferredSize().width, 26));
            pb.addActionListener(e -> {
                slBright.setValue(Integer.parseInt(pr[1]));
                slContrast.setValue(Integer.parseInt(pr[2]));
                slSat.setValue(Integer.parseInt(pr[3]));
                slSharp.setValue(Integer.parseInt(pr[4]));
                slWarm.setValue(Integer.parseInt(pr[5]));
                slOutline.setValue(Integer.parseInt(pr[6]));
                chkAlpha.setSelected("1".equals(pr[7]));
                chkShadow.setSelected("1".equals(pr[8]));
                chkInvert.setSelected(false);
                refreshPreview.run();
            });
            presetBar.add(pb);
        }

        cmbPhoto.addActionListener(e -> {
            beforeBox.repaint();
            refreshPreview.run();
        });
        slBright.addChangeListener(e -> refreshPreview.run());
        slContrast.addChangeListener(e -> refreshPreview.run());
        slSat.addChangeListener(e -> refreshPreview.run());
        slSharp.addChangeListener(e -> refreshPreview.run());
        slWarm.addChangeListener(e -> refreshPreview.run());
        slOutline.addChangeListener(e -> refreshPreview.run());
        chkAlpha.addActionListener(e -> refreshPreview.run());
        chkShadow.addActionListener(e -> refreshPreview.run());
        chkInvert.addActionListener(e -> refreshPreview.run());

        // Footer
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(StudioTheme.BG_SHELL);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 16, 10, 16)));
        StudioButton btnReset = new StudioButton("Reset", null, ButtonVariant.GHOST);
        btnReset.addActionListener(e -> {
            slBright.setValue(0);
            slContrast.setValue(100);
            slSat.setValue(100);
            slSharp.setValue(0);
            slWarm.setValue(0);
            slOutline.setValue(0);
            chkAlpha.setSelected(false);
            chkShadow.setSelected(false);
            chkInvert.setSelected(false);
            cmbUpscale.setSelectedIndex(0);
            refreshPreview.run();
        });
        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);
        StudioButton btnCancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        btnCancel.addActionListener(e -> dlg.dispose());
        StudioButton btnApply = new StudioButton("Apply Effects", IconKind.SPARKLE, ButtonVariant.PRIMARY);
        btnApply.addActionListener(e -> {
            pushUndo();
            String upStr = (String) cmbUpscale.getSelectedItem();
            double up = upStr != null && upStr.startsWith("2.0") ? 2.0
                    : (upStr != null && upStr.startsWith("1.5") ? 1.5 : 1.0);
            int br = slBright.getValue();
            double ct = slContrast.getValue() / 100.0;
            double sat = slSat.getValue() / 100.0;
            int sh = slSharp.getValue();
            int wm = slWarm.getValue();
            int outPx = slOutline.getValue();
            boolean ca = chkAlpha.isSelected();
            boolean ds = chkShadow.isSelected();
            boolean inv = chkInvert.isSelected();
            List<PhotoItem> targets = chkAll.isSelected()
                    ? new ArrayList<>(loadedPhotos)
                    : Collections.singletonList(loadedPhotos.get(Math.max(0, cmbPhoto.getSelectedIndex())));
            for (PhotoItem it : targets) {
                it.img = engine.applyEffects(it.img, up, br, ct, sat, sh, wm, ca, outPx, ds, inv);
            }
            manualPlacements.clear();
            renderPhotosList();
            runProcessing();
            setStatus("Applied effects to " + targets.size() + " photo(s)", StudioTheme.SUCCESS);
            dlg.dispose();
        });
        rightBtns.add(btnCancel);
        rightBtns.add(btnApply);
        footer.add(btnReset, BorderLayout.WEST);
        footer.add(rightBtns, BorderLayout.EAST);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(previewWrap, BorderLayout.CENTER);
        dlg.add(ctrlScroll, BorderLayout.EAST);
        dlg.add(footer, BorderLayout.SOUTH);
        dlg.setLocationRelativeTo(this);
        refreshPreview.run();
        dlg.setVisible(true);
    }

    private JPanel sliderRow(String label, JSlider slider, java.util.function.IntFunction<String> fmt) {
        JPanel p = new JPanel(new BorderLayout(0, 3));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel l = new JLabel(label);
        l.setFont(StudioTheme.FONT_SMALL);
        l.setForeground(StudioTheme.TEXT_SECONDARY);
        JLabel val = new JLabel(fmt.apply(slider.getValue()));
        val.setFont(StudioTheme.FONT_SMALL_BOLD);
        val.setForeground(StudioTheme.CYAN);
        slider.addChangeListener(e -> val.setText(fmt.apply(slider.getValue())));
        top.add(l, BorderLayout.WEST);
        top.add(val, BorderLayout.EAST);
        p.add(top, BorderLayout.NORTH);
        p.add(slider, BorderLayout.CENTER);
        return p;
    }

    private BufferedImage scaleForPreview(BufferedImage src, int maxDim) {
        int w = src.getWidth(), h = src.getHeight();
        if (Math.max(w, h) <= maxDim)
            return src;
        double s = (double) maxDim / Math.max(w, h);
        int nw = Math.max(1, (int) Math.round(w * s));
        int nh = Math.max(1, (int) Math.round(h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    private JPanel createPreviewBox(String label, java.util.function.Supplier<BufferedImage> imgSupplier) {
        StudioCard box = new StudioCard(10);
        box.setCardColors(StudioTheme.BG_INPUT, StudioTheme.BORDER);
        box.setLayout(new BorderLayout());
        JLabel lbl = new JLabel(label);
        lbl.setFont(StudioTheme.FONT_MICRO);
        lbl.setForeground(StudioTheme.TEXT_MUTED);
        lbl.setBorder(new EmptyBorder(8, 12, 4, 12));
        JPanel canvas = new JPanel() {
            {
                setOpaque(false);
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                int w = getWidth(), h = getHeight();
                int pad = 10;
                RoundRectangle2D clip = new RoundRectangle2D.Float(pad, pad, w - pad * 2, h - pad * 2, 8, 8);
                g2.setClip(clip);
                int cs = 10;
                for (int y = pad; y < h - pad; y += cs) {
                    for (int x = pad; x < w - pad; x += cs) {
                        g2.setColor((((x - pad) / cs + (y - pad) / cs) % 2 == 0)
                                ? new Color(54, 54, 54)
                                : new Color(38, 38, 38));
                        g2.fillRect(x, y, cs, cs);
                    }
                }
                BufferedImage img = imgSupplier.get();
                if (img != null) {
                    double s = Math.min((double) (w - pad * 2 - 20) / img.getWidth(),
                            (double) (h - pad * 2 - 20) / img.getHeight());
                    int dw = Math.max(1, (int) Math.round(img.getWidth() * s));
                    int dh = Math.max(1, (int) Math.round(img.getHeight() * s));
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g2.drawImage(img, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
                }
                g2.dispose();
            }
        };
        box.add(lbl, BorderLayout.NORTH);
        box.add(canvas, BorderLayout.CENTER);
        return box;
    }

    private void openOutputFolder() {
        try {
            Desktop.getDesktop().open(outputDir);
        } catch (Exception ignored) {
        }
    }

    private void updatePageNav() {
        int total = multiPages != null ? Math.max(1, multiPages.size()) : 1;
        lblPageInfo.setText("Page " + (currentPageIdx + 1) + " / " + total);
        btnPrevPage.setEnabled(currentPageIdx > 0);
        btnNextPage.setEnabled(multiPages != null && currentPageIdx + 1 < multiPages.size());
    }

    public void showPage(int idx) {
        if (multiPages == null || idx < 0 || idx >= multiPages.size())
            return;
        currentPageIdx = idx;
        selectedStickerIdx = -1;
        StickerEngine.SheetPage p = multiPages.get(idx);
        sheetImg = p.sheetImg;
        sheetPolys = p.sheetPolys;
        pageW = p.widthPx;
        pageH = p.heightPx;
        previewImg = engine.renderPreview(sheetImg, sheetPolys);
        updatePageNav();
        updateUsageBadge();
        refreshLayersPanel();
        canvasPanel.repaint();
    }

    private void refreshLicenseUI() {
        boolean pro = licenseManager.isLicensed();
        if (pro) {
            setTitle("Sticker Studio Pro v" + APP_VERSION + " — PRO (" + licenseManager.getLicensedTo() + ")");
            btnLicense.setText("Pro");
            btnLicense.setVariant(ButtonVariant.SUCCESS);
        } else {
            setTitle("Sticker Studio Pro v" + APP_VERSION + " — Trial");
            btnLicense.setText("License");
            btnLicense.setVariant(ButtonVariant.SECONDARY);
        }
        for (StudioBadge b : proBadges) {
            b.setVisible(!pro);
        }
    }

    private void openLicenseDialog() {
        JDialog dlg = new JDialog(this, licenseManager.isLicensed() ? "Pro License" : "Activate Pro License", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 14));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(20, 22, 18, 22));

        if (licenseManager.isLicensed()) {
            JLabel hdr = new JLabel("Pro License Active");
            hdr.setFont(StudioTheme.FONT_TITLE);
            hdr.setForeground(StudioTheme.SUCCESS);
            JLabel info = new JLabel(
                    "<html>Licensed to: <b>" + SecurityGuard.escapeHtml(licenseManager.getLicensedTo()) +
                            "</b><br/>Key: " + SecurityGuard.escapeHtml(licenseManager.getLicenseKey()) + "</html>");
            info.setFont(StudioTheme.FONT_BODY);
            info.setForeground(StudioTheme.TEXT_SECONDARY);
            dlg.add(hdr, BorderLayout.NORTH);
            dlg.add(info, BorderLayout.CENTER);

            JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            bot.setOpaque(false);
            StudioButton deact = new StudioButton("Deactivate", null, ButtonVariant.DANGER);
            deact.addActionListener(e -> {
                licenseManager.deactivate();
                refreshLicenseUI();
                dlg.dispose();
            });
            StudioButton close = new StudioButton("Done", null, ButtonVariant.SECONDARY);
            close.addActionListener(e -> dlg.dispose());
            bot.add(deact);
            bot.add(close);
            dlg.add(bot, BorderLayout.SOUTH);
        } else {
            JPanel head = new JPanel(new GridLayout(2, 1, 0, 3));
            head.setOpaque(false);
            JLabel hdr = new JLabel("Activate Sticker Studio Pro");
            hdr.setFont(StudioTheme.FONT_TITLE);
            hdr.setForeground(StudioTheme.TEXT_PRIMARY);
            JLabel sub = new JLabel("Enter your license key to unlock vector, PDF, DXF, ZIP & AI tools.");
            sub.setFont(StudioTheme.FONT_SMALL);
            sub.setForeground(StudioTheme.TEXT_SECONDARY);
            head.add(hdr);
            head.add(sub);

            JTextField tf = new JTextField(28);
            tf.setBackground(StudioTheme.BG_INPUT);
            tf.setForeground(StudioTheme.TEXT_PRIMARY);
            tf.setCaretColor(StudioTheme.CYAN);
            tf.setFont(StudioTheme.FONT_BODY_BOLD);
            tf.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, true),
                    new EmptyBorder(8, 10, 8, 10)));

            JLabel err = new JLabel(" ");
            err.setFont(StudioTheme.FONT_SMALL);
            err.setForeground(StudioTheme.DANGER);

            JPanel body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setOpaque(false);

            // Machine ID row with Copy button
            String myMid = LicenseManager.getMachineId();
            StudioCard midCard = new StudioCard(8);
            midCard.setCardColors(StudioTheme.BG_INPUT, StudioTheme.BORDER);
            midCard.setLayout(new BorderLayout(8, 0));
            midCard.setBorder(new EmptyBorder(8, 12, 8, 8));
            midCard.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel midLbl = new JLabel("Your Machine ID:  " + myMid);
            midLbl.setFont(StudioTheme.FONT_BODY_BOLD);
            midLbl.setForeground(StudioTheme.CYAN);
            StudioButton copyBtn = new StudioButton("Copy ID", IconKind.COPY, ButtonVariant.SECONDARY);
            copyBtn.setFont(StudioTheme.FONT_SMALL_BOLD);
            copyBtn.setPreferredSize(new Dimension(92, 26));
            copyBtn.addActionListener(e -> {
                java.awt.datatransfer.StringSelection sel = new java.awt.datatransfer.StringSelection(myMid);
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, sel);
                copyBtn.setText("Copied!");
            });
            midCard.add(midLbl, BorderLayout.CENTER);
            midCard.add(copyBtn, BorderLayout.EAST);

            JLabel lbl = new JLabel("Format: SSP-CUST-MACHINEID-XXXX-XXXX-XXXX");
            lbl.setFont(StudioTheme.FONT_SMALL);
            lbl.setForeground(StudioTheme.TEXT_MUTED);
            lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
            tf.setAlignmentX(Component.LEFT_ALIGNMENT);
            err.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(midCard);
            body.add(Box.createVerticalStrut(12));
            body.add(lbl);
            body.add(Box.createVerticalStrut(6));
            body.add(tf);
            body.add(Box.createVerticalStrut(4));
            body.add(err);

            JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            bot.setOpaque(false);
            StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.GHOST);
            cancel.addActionListener(e -> dlg.dispose());
            StudioButton activate = new StudioButton("Activate", IconKind.KEY, ButtonVariant.PRIMARY);
            activate.addActionListener(e -> {
                String key = tf.getText();
                if (licenseManager.activate(key)) {
                    refreshLicenseUI();
                    setStatus("Pro License activated for " + licenseManager.getLicensedTo(), StudioTheme.SUCCESS);
                    dlg.dispose();
                } else {
                    String msg = licenseManager.getLastError();
                    err.setText(msg.isBlank() ? "Invalid license key. Please check and try again." : msg);
                }
            });
            bot.add(cancel);
            bot.add(activate);

            dlg.add(head, BorderLayout.NORTH);
            dlg.add(body, BorderLayout.CENTER);
            dlg.add(bot, BorderLayout.SOUTH);
        }
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private void openAboutDialog() {
        JDialog dlg = new JDialog(this, "About Sticker Studio Pro", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 14));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(20, 24, 18, 24));

        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        head.setOpaque(false);
        head.add(buildBrandIcon(40));
        JPanel ht = new JPanel(new GridLayout(2, 1, 0, 2));
        ht.setOpaque(false);
        JLabel t = new JLabel("Sticker Studio Pro v" + APP_VERSION);
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel s = new JLabel("Die-Cut Contour & Plotter Sheet Engine");
        s.setFont(StudioTheme.FONT_SMALL);
        s.setForeground(StudioTheme.CYAN);
        ht.add(t);
        ht.add(s);
        head.add(ht);

        StudioCard shortcuts = new StudioCard(8);
        shortcuts.setLayout(new GridLayout(8, 2, 12, 6));
        shortcuts.setBorder(new EmptyBorder(12, 14, 12, 14));
        String[][] rows = {
                { "Ctrl + O", "Open Photos" },
                { "Ctrl + S / Shift+S", "Save / Choose Format" },
                { "Ctrl + P", "Print Sheet Directly" },
                { "Ctrl + Shift + A", "Toggle Auto-Save" },
                { "Ctrl + Z / Y", "Undo / Redo" },
                { "Ctrl + D / Del", "Duplicate / Remove" },
                { "R / F / V", "Rotate / Flip H / Flip V" },
                { "Security", "AES-256-GCM · " + SecurityGuard.currentBuildFingerprint() }
        };
        for (String[] r : rows) {
            JLabel k = new JLabel(r[0]);
            k.setFont(StudioTheme.FONT_SMALL_BOLD);
            k.setForeground(StudioTheme.TEXT_PRIMARY);
            JLabel v = new JLabel(r[1]);
            v.setFont(StudioTheme.FONT_SMALL);
            v.setForeground(StudioTheme.TEXT_SECONDARY);
            shortcuts.add(k);
            shortcuts.add(v);
        }

        JPanel bot = new JPanel(new BorderLayout());
        bot.setOpaque(false);
        JLabel lic = new JLabel("License: "
                + (licenseManager.isLicensed() ? "PRO (" + licenseManager.getLicensedTo() + ")" : "Trial Mode"));
        lic.setFont(StudioTheme.FONT_SMALL);
        lic.setForeground(licenseManager.isLicensed() ? StudioTheme.SUCCESS : StudioTheme.TEXT_MUTED);
        JPanel botBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botBtns.setOpaque(false);
        StudioButton whatsNewBtn = new StudioButton("What's New", IconKind.SPARKLE, ButtonVariant.ACCENT_SOFT);
        whatsNewBtn.addActionListener(e -> { dlg.dispose(); openWhatsNewDialog(); });
        StudioButton ok = new StudioButton("Close", null, ButtonVariant.SECONDARY);
        ok.addActionListener(e -> dlg.dispose());
        botBtns.add(whatsNewBtn);
        botBtns.add(ok);
        bot.add(lic, BorderLayout.WEST);
        bot.add(botBtns, BorderLayout.EAST);

        dlg.add(head, BorderLayout.NORTH);
        dlg.add(shortcuts, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    // ── Export Routines ──────────────────────────────────────────────
    private File chooseSave(String defName, String extDesc, String ext) {
        if (sheetImg == null) {
            setStatus("Load and process a photo before exporting", StudioTheme.CYAN);
            return null;
        }
        if (chkFillSpace.isSelected() && chkSheetMode.isSelected()
                && !"Manual (Drag)".equals(placementMode)
                && !lastTemplates.isEmpty() && multiPages != null && !multiPages.isEmpty()) {
            try {
                String preset = (String) cmbPreset.getSelectedItem();
                double[] custom = "Custom".equals(preset)
                        ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                                ((Number) spnCustomH.getValue()).doubleValue() }
                        : null;
                for (int i = 0; i < multiPages.size(); i++) {
                    multiPages.set(i, engine.fillRemainingSpace(
                            multiPages.get(i), lastTemplates, preset, custom,
                            ((Number) spnSpacing.getValue()).doubleValue(),
                            ((Number) spnMargin.getValue()).doubleValue(),
                            chkRegMarks.isSelected(), chkAutoRotate.isSelected()));
                }
                int idx = Math.max(0, Math.min(currentPageIdx, multiPages.size() - 1));
                StickerEngine.SheetPage cur = multiPages.get(idx);
                sheetImg = cur.sheetImg;
                sheetPolys = cur.sheetPolys;
                previewImg = engine.renderPreview(sheetImg, sheetPolys);
                canvasPanel.repaint();
            } catch (Exception ignored) {
            }
        }
        if (!licenseManager.isLicensed() && !"png".equalsIgnoreCase(ext)
                && !"jpg".equalsIgnoreCase(ext) && !"bmp".equalsIgnoreCase(ext)) {
            int opt = JOptionPane.showConfirmDialog(this,
                    "Commercial vector/PDF exports (DXF, SVG, PDF, ZIP) require a Pro License.\n" +
                            "Trial mode allows Preview PNG export.\n\nActivate a Pro License key now?",
                    "Pro License Required", JOptionPane.YES_NO_OPTION);
            if (opt == JOptionPane.YES_OPTION)
                openLicenseDialog();
            if (!licenseManager.isLicensed())
                return null;
        }
        String baseDef = defName.toLowerCase(Locale.US).endsWith("." + ext.toLowerCase(Locale.US))
                ? defName.substring(0, defName.length() - ext.length() - 1)
                : defName;
        return promptSaveFile(outputDir, baseDef, extDesc, ext);
    }

    /**
     * Dark modal prompting the user for a custom file name (and optional folder) before saving.
     */
    private File promptSaveFile(File defaultDir, String defaultBaseName, String extDesc, String ext) {
        final File[] chosen = { null };
        final File[] targetDir = { defaultDir != null ? defaultDir : outputDir };

        JDialog dlg = new JDialog(this, "Save " + extDesc, true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 12));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(18, 22, 16, 22));

        JLabel hdr = new JLabel("Save " + extDesc);
        hdr.setFont(StudioTheme.FONT_TITLE);
        hdr.setForeground(StudioTheme.TEXT_PRIMARY);

        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        JLabel lblName = new JLabel("File name:");
        lblName.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblName.setForeground(StudioTheme.TEXT_SECONDARY);
        lblName.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel nameRow = new JPanel(new BorderLayout(6, 0));
        nameRow.setOpaque(false);
        nameRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JTextField tfName = new JTextField(defaultBaseName, 24);
        tfName.setBackground(StudioTheme.BG_INPUT);
        tfName.setForeground(StudioTheme.TEXT_PRIMARY);
        tfName.setCaretColor(StudioTheme.ACCENT_HOVER);
        tfName.setFont(StudioTheme.FONT_BODY_BOLD);
        tfName.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1, false),
                new EmptyBorder(7, 10, 7, 10)));
        tfName.selectAll();
        StudioBadge extBadge = new StudioBadge("." + ext.toLowerCase(Locale.US),
                StudioTheme.BG_CARD, StudioTheme.TEXT_SECONDARY, StudioTheme.BORDER_STRONG);
        extBadge.setFont(StudioTheme.FONT_BODY_BOLD);
        extBadge.setPreferredSize(new Dimension(56, 32));
        nameRow.add(tfName, BorderLayout.CENTER);
        nameRow.add(extBadge, BorderLayout.EAST);

        JPanel folderRow = new JPanel(new BorderLayout(6, 0));
        folderRow.setOpaque(false);
        folderRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel lblDir = new JLabel("Folder: " + targetDir[0].getAbsolutePath());
        lblDir.setFont(StudioTheme.FONT_SMALL);
        lblDir.setForeground(StudioTheme.TEXT_MUTED);
        StudioButton btnBrowse = new StudioButton("Change…", IconKind.FOLDER, ButtonVariant.SECONDARY);
        btnBrowse.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnBrowse.setPreferredSize(new Dimension(96, 26));
        btnBrowse.addActionListener(e -> {
            JFileChooser fc = new JFileChooser(targetDir[0]);
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(dlg) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
                targetDir[0] = fc.getSelectedFile();
                lblDir.setText("Folder: " + targetDir[0].getAbsolutePath());
            }
        });
        folderRow.add(lblDir, BorderLayout.CENTER);
        folderRow.add(btnBrowse, BorderLayout.EAST);

        body.add(lblName);
        body.add(Box.createVerticalStrut(6));
        body.add(nameRow);
        body.add(Box.createVerticalStrut(10));
        body.add(folderRow);

        Runnable confirm = () -> {
            String raw = tfName.getText() == null ? "" : tfName.getText().trim();
            if (raw.isEmpty()) raw = defaultBaseName;
            if (!raw.toLowerCase(Locale.US).endsWith("." + ext.toLowerCase(Locale.US))) {
                raw = raw + "." + ext.toLowerCase(Locale.US);
            }
            try {
                targetDir[0].mkdirs();
                chosen[0] = SecurityGuard.resolveSafeChild(targetDir[0], raw);
                dlg.dispose();
            } catch (Exception ex) {
                setStatus("Invalid file name", StudioTheme.DANGER);
            }
        };
        tfName.addActionListener(e -> confirm.run());

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bot.setOpaque(false);
        StudioButton btnCancel = new StudioButton("Cancel", null, ButtonVariant.GHOST);
        btnCancel.addActionListener(e -> dlg.dispose());
        StudioButton btnSaveOk = new StudioButton("Save", IconKind.SAVE, ButtonVariant.PRIMARY);
        btnSaveOk.addActionListener(e -> confirm.run());
        bot.add(btnCancel);
        bot.add(btnSaveOk);

        dlg.add(hdr, BorderLayout.NORTH);
        dlg.add(body, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.getRootPane().registerKeyboardAction(e -> dlg.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dlg.setVisible(true);
        return chosen[0];
    }

    private boolean confirmPreflightBeforeExport(String formatLabel) {
        int dpi = getSelectedDpi();
        double safeMarginMm = spnMargin != null ? ((Number) spnMargin.getValue()).doubleValue() : 5.0;
        SheetExporter exporter = new SheetExporter(engine);
        PreflightChecker.Report report = exporter.preflight(multiPages, dpi, Math.max(0.0, safeMarginMm - 1.0));
        if (report.isReadyToPrint()) {
            return true;
        }
        String heading = report.hasErrors()
                ? "Preflight found " + report.errorCount + " error(s) before " + formatLabel + " export:"
                : "Preflight found " + report.warnCount + " warning(s) before " + formatLabel + " export:";
        int choice = JOptionPane.showConfirmDialog(
                this,
                heading + "\n\n" + report.formatSummary() + "\n\nExport anyway?",
                "Preflight Check — " + formatLabel,
                JOptionPane.YES_NO_OPTION,
                report.hasErrors() ? JOptionPane.ERROR_MESSAGE : JOptionPane.WARNING_MESSAGE);
        return choice == JOptionPane.YES_OPTION;
    }

    private void exportDxf() {
        if (!confirmPreflightBeforeExport("DXF"))
            return;
        File f = chooseSave("sticker_cutlines.dxf", "AutoCAD DXF", "dxf");
        if (f == null)
            return;
        try {
            new SheetExporter(engine).exportDxf(sheetPolys, pageH, f);
            setStatus("Saved DXF: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception e) {
            setStatus("DXF export failed: " + e.getMessage(), StudioTheme.DANGER);
        }
    }

    private void exportSvg() {
        if (!confirmPreflightBeforeExport("SVG"))
            return;
        File f = chooseSave("sticker_cutlines.svg", "SVG Vector", "svg");
        if (f == null)
            return;
        try {
            new SheetExporter(engine).exportSvg(pageW, pageH, sheetPolys, f, sheetImg);
            setStatus("Saved SVG: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception e) {
            setStatus("SVG export failed: " + e.getMessage(), StudioTheme.DANGER);
        }
    }

    private boolean isCmykPdfSelected() {
        return cmbPdfColor == null || String.valueOf(cmbPdfColor.getSelectedItem()).startsWith("CMYK");
    }

    private void exportPdf(String key, String defName) {
        exportPdf(key, defName, isCmykPdfSelected());
    }

    private void exportPdf(String key, String defName, boolean cmykMode) {
        if (!confirmPreflightBeforeExport(cmykMode ? "CMYK PDF" : "RGB PDF"))
            return;
        File f = chooseSave(defName, "PDF File", "pdf");
        if (f == null)
            return;
        java.nio.file.Path tmpDir = null;
        try {
            tmpDir = Files.createTempDirectory("ssp_pdf_");
            Map<String, File> res = new SheetExporter(engine).exportMultipagePdfPackage(
                    multiPages, tmpDir.toFile(), "export_tmp", cmykMode);
            Files.move(res.get(key).toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            setStatus("Saved " + (cmykMode ? "CMYK " : "RGB ") + "PDF: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception e) {
            setStatus("PDF export failed: " + e.getMessage(), StudioTheme.DANGER);
        } finally {
            SecurityGuard.deleteTempTree(tmpDir);
        }
    }

    private void exportPng() {
        exportRaster("png", "PNG Image");
    }

    /**
     * Sends the current artwork sheet directly to a system printer via Java Print
     * API.
     */
    private void printCurrentSheet() {
        if (sheetImg == null || multiPages == null || multiPages.isEmpty()) {
            setStatus("Add and process photos before printing", StudioTheme.WARNING);
            return;
        }
        java.awt.print.PrinterJob job = java.awt.print.PrinterJob.getPrinterJob();
        job.setJobName("Sticker Studio Pro Sheet");
        job.setPrintable((graphics, pageFormat, pageIndex) -> {
            if (pageIndex >= multiPages.size())
                return java.awt.print.Printable.NO_SUCH_PAGE;
            Graphics2D g2 = (Graphics2D) graphics;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            BufferedImage img = multiPages.get(pageIndex).sheetImg;
            double ix = pageFormat.getImageableX();
            double iy = pageFormat.getImageableY();
            double iw = pageFormat.getImageableWidth();
            double ih = pageFormat.getImageableHeight();
            double scale = Math.min(iw / img.getWidth(), ih / img.getHeight());
            int dw = (int) Math.round(img.getWidth() * scale);
            int dh = (int) Math.round(img.getHeight() * scale);
            g2.drawImage(img, (int) Math.round(ix + (iw - dw) / 2.0), (int) Math.round(iy + (ih - dh) / 2.0), dw, dh,
                    null);
            return java.awt.print.Printable.PAGE_EXISTS;
        });
        if (job.printDialog()) {
            try {
                job.print();
                setStatus("Sent " + multiPages.size() + " page(s) to printer", StudioTheme.SUCCESS);
            } catch (Exception ex) {
                setStatus("Print failed: " + ex.getMessage(), StudioTheme.DANGER);
            }
        }
    }

    /**
     * Exports every generated sheet page as sticker_page_1.png, sticker_page_2.png,
     * ...
     */
    private void exportAllPagesPng() {
        if (multiPages == null || multiPages.isEmpty()) {
            setStatus("Add and process photos first", StudioTheme.WARNING);
            return;
        }
        try {
            outputDir.mkdirs();
            for (int i = 0; i < multiPages.size(); i++) {
                StickerEngine.SheetPage p = multiPages.get(i);
                BufferedImage img = engine.renderPreview(p.sheetImg, p.sheetPolys);
                File out = new File(outputDir, "sticker_page_" + (i + 1) + ".png");
                engine.exportPngPreview(img, out);
            }
            setStatus("Exported " + multiPages.size() + " page(s) to output folder", StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Multi-page export failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void exportRaster(String ext, String desc) {
        File f = chooseSave("sticker_preview." + ext, desc, ext);
        if (f == null)
            return;
        try {
            if ("png".equalsIgnoreCase(ext)) {
                engine.exportPngPreview(previewImg, f);
            } else {
                BufferedImage rgb = new BufferedImage(previewImg.getWidth(), previewImg.getHeight(),
                        BufferedImage.TYPE_INT_RGB);
                Graphics2D g = rgb.createGraphics();
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
                g.drawImage(previewImg, 0, 0, null);
                g.dispose();
                javax.imageio.ImageIO.write(rgb, ext.toLowerCase(Locale.US), f);
            }
            setStatus("Saved " + ext.toUpperCase(Locale.US) + ": " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception e) {
            setStatus(ext.toUpperCase(Locale.US) + " export failed: " + e.getMessage(), StudioTheme.DANGER);
        }
    }

    private void openSaveAsDialog() {
        if (loadedPhotos.isEmpty() || previewImg == null) {
            savePreferences();
            setStatus("Settings saved — add photos to export files", StudioTheme.CYAN);
            return;
        }
        JDialog dlg = new JDialog(this, "Save As / Choose Format", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 12));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(18, 20, 16, 20));

        JPanel head = new JPanel(new GridLayout(2, 1, 0, 2));
        head.setOpaque(false);
        JLabel t = new JLabel("Choose File Extension to Save");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel s = new JLabel("Select PDF, vector plotter formats, raster images, or a complete ZIP bundle.");
        s.setFont(StudioTheme.FONT_SMALL);
        s.setForeground(StudioTheme.TEXT_SECONDARY);
        head.add(t);
        head.add(s);

        JPanel grid = new JPanel(new GridLayout(3, 3, 8, 8));
        grid.setOpaque(false);

        String[][] opts = {
                { ".PDF  Print & Cut", "Artwork + reg + cutlines", "pdf_comb" },
                { ".PDF  Cutlines Only", "Plotter vector paths", "pdf_cut" },
                { ".PDF  Artwork Only", "Clean print sheet", "pdf_art" },
                { ".SVG  Vector", "Cutter & web scalable", "svg" },
                { ".DXF  AutoCAD", "Laser / CAD plotter", "dxf" },
                { ".PNG  Image", "Lossless · Free in Trial", "png" },
                { ".JPG  Image", "Compact · Free in Trial", "jpg" },
                { ".BMP  Bitmap", "Uncompressed · Free", "bmp" },
                { ".ZIP  All Formats", "Complete bundle", "zip" }
        };
        for (String[] o : opts) {
            StudioCard c = new StudioCard(5);
            c.setLayout(new GridLayout(2, 1, 0, 2));
            c.setBorder(new EmptyBorder(10, 12, 10, 12));
            c.setPreferredSize(new Dimension(150, 56));
            c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JLabel n = new JLabel(o[0], SwingConstants.LEFT);
            n.setFont(StudioTheme.FONT_BODY_BOLD);
            n.setForeground(StudioTheme.TEXT_PRIMARY);
            JLabel d = new JLabel(o[1], SwingConstants.LEFT);
            d.setFont(StudioTheme.FONT_MICRO);
            d.setForeground(StudioTheme.TEXT_MUTED);
            c.add(n);
            c.add(d);
            c.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    c.setCardColors(StudioTheme.BG_CARD_HOVER, StudioTheme.ACCENT);
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    c.setCardColors(StudioTheme.BG_CARD, StudioTheme.BORDER);
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    dlg.dispose();
                    switch (o[2]) {
                        case "pdf_comb" -> exportPdf("combined_pdf", "print_and_cut.pdf");
                        case "pdf_cut" -> exportPdf("cutlines_pdf", "cutlines_only.pdf");
                        case "pdf_art" -> exportPdf("artwork_pdf", "artwork_only.pdf");
                        case "svg" -> exportSvg();
                        case "dxf" -> exportDxf();
                        case "png" -> exportPng();
                        case "jpg" -> exportRaster("jpg", "JPEG Image");
                        case "bmp" -> exportRaster("bmp", "BMP Image");
                        case "zip" -> exportZip();
                    }
                }
            });
            grid.add(c);
        }

        JPanel bot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bot.setOpaque(false);
        StudioButton quick = new StudioButton("Quick Snapshot (Ctrl+S)", IconKind.SAVE, ButtonVariant.SECONDARY);
        quick.addActionListener(e -> {
            dlg.dispose();
            performManualSave();
        });
        StudioButton cancel = new StudioButton("Cancel", null, ButtonVariant.GHOST);
        cancel.addActionListener(e -> dlg.dispose());
        bot.add(quick);
        bot.add(cancel);

        dlg.add(head, BorderLayout.NORTH);
        dlg.add(grid, BorderLayout.CENTER);
        dlg.add(bot, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private void exportZip() {
        File f = chooseSave("sticker_cutlines_all.zip", "ZIP Archive", "zip");
        if (f == null)
            return;
        java.nio.file.Path tmpDir = null;
        try {
            tmpDir = Files.createTempDirectory("ssp_zip_");
            File tmp = tmpDir.toFile();
            File dxf = new File(tmp, "sticker_cutlines.dxf");
            File svg = new File(tmp, "sticker_cutlines.svg");
            File png = new File(tmp, "sticker_preview.png");
            engine.exportDxf(sheetPolys, pageH, dxf);
            engine.exportSvg(pageW, pageH, sheetPolys, svg, sheetImg);
            engine.exportPngPreview(previewImg, png);
            Map<String, File> pdfs = new SheetExporter(engine).exportMultipagePdfPackage(
                    multiPages, tmp, "sticker_sheet", isCmykPdfSelected());
            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
                for (File pf : new File[] { dxf, svg, png, pdfs.get("combined_pdf"), pdfs.get("artwork_pdf"),
                        pdfs.get("cutlines_pdf") }) {
                    zos.putNextEntry(new ZipEntry(pf.getName()));
                    Files.copy(pf.toPath(), zos);
                    zos.closeEntry();
                }
            }
            setStatus("Saved ZIP archive: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception e) {
            setStatus("ZIP export failed: " + e.getMessage(), StudioTheme.DANGER);
        } finally {
            SecurityGuard.deleteTempTree(tmpDir);
        }
    }

    // ── Studio Canvas with Dot Grid, Drop Shadow & Empty Dropzone ────
    class CanvasPanel extends JPanel {
        private int dragIdx = -1;
        private int resizeIdx = -1;
        private int resizeCorner = -1; // 0=TL, 1=TR, 2=BL, 3=BR
        private Rectangle resizeStartRect;
        private BufferedImage resizeOrigImg;
        private List<List<Point2D.Double>> resizeOrigPolys;
        private double grabDx, grabDy;
        private Point panStart;
        private boolean dragHover = false;

        CanvasPanel() {
            setBackground(StudioTheme.BG_CANVAS);
            new DropTarget(this, new DropTargetAdapter() {
                @Override
                public void dragEnter(DropTargetDragEvent dtde) {
                    dragHover = true;
                    repaint();
                }

                @Override
                public void dragExit(DropTargetEvent dte) {
                    dragHover = false;
                    repaint();
                }

                @Override
                @SuppressWarnings("unchecked")
                public void drop(DropTargetDropEvent dtde) {
                    dragHover = false;
                    try {
                        dtde.acceptDrop(DnDConstants.ACTION_COPY);
                        List<File> dropped = (List<File>) dtde.getTransferable()
                                .getTransferData(DataFlavor.javaFileListFlavor);
                        if (dropped != null && !dropped.isEmpty()) {
                            addFiles(dropped.toArray(new File[0]));
                        }
                    } catch (Exception ignored) {
                    }
                    repaint();
                }
            });
            addMouseWheelListener(e -> {
                if (previewImg == null) return;
                double oldScale = canvasScale;
                double factor = e.getWheelRotation() < 0 ? 1.18 : (1.0 / 1.18);
                double newScale = Math.max(0.05, Math.min(8.0, oldScale * factor));
                // Zoom directly toward the mouse cursor position
                double mx = e.getX(), my = e.getY();
                double docX = (mx - originX()) / oldScale;
                double docY = (my - originY()) / oldScale;
                canvasScale = newScale;
                double newOx = (getWidth() - previewImg.getWidth() * newScale) / 2.0;
                double newOy = (getHeight() - previewImg.getHeight() * newScale) / 2.0;
                panX = mx - docX * newScale - newOx;
                panY = my - docY * newScale - newOy;
                updateZoomLabel();
                repaint();
            });
            MouseAdapter ma = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (previewImg == null) {
                        Rectangle dz = dropZoneBounds();
                        if (dz.contains(e.getPoint()))
                            openFiles();
                        return;
                    }
                    if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                        List<StickerEngine.Placement> list = currentPagePlacements();
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        for (int i = list.size() - 1; i >= 0; i--) {
                            StickerEngine.Placement p = list.get(i);
                            if (sx >= p.x && sx <= p.x + p.img.getWidth() && sy >= p.y
                                    && sy <= p.y + p.img.getHeight()) {
                                int photoIdx = resolvePhotoIdxFromPlacement(p.sourceIdx);
                                if (photoIdx >= 0) {
                                    PhotoItem pi = loadedPhotos.get(photoIdx);
                                    if (isEditableItem(pi)) {
                                        editPhotoItem(photoIdx);
                                    }
                                }
                                break;
                            }
                        }
                    }
                }

                @Override
                public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isRightMouseButton(e) && previewImg != null) {
                        List<StickerEngine.Placement> list = currentPagePlacements();
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        int hit = -1;
                        for (int i = list.size() - 1; i >= 0; i--) {
                            StickerEngine.Placement p = list.get(i);
                            if (sx >= p.x && sx <= p.x + p.img.getWidth() && sy >= p.y
                                    && sy <= p.y + p.img.getHeight()) {
                                hit = i;
                                break;
                            }
                        }
                        if (hit >= 0) {
                            selectedStickerIdx = hit;
                            repaint();
                            showStickerContextMenu(e.getX(), e.getY());
                            return;
                        }
                        showCanvasContextMenu(e.getX(), e.getY());
                        return;
                    }
                    if (SwingUtilities.isRightMouseButton(e) && previewImg == null) {
                        showCanvasContextMenu(e.getX(), e.getY());
                        return;
                    }
                    if (SwingUtilities.isMiddleMouseButton(e)) {
                        panStart = e.getPoint();
                        return;
                    }
                    if (previewImg != null) {
                        List<StickerEngine.Placement> list = currentPagePlacements();
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        // Check corner resize handles of currently selected sticker first (skip if locked)
                        if (selectedStickerIdx >= 0 && selectedStickerIdx < list.size()
                                && !lockedStickerIndices.contains(selectedStickerIdx)) {
                            StickerEngine.Placement sp = list.get(selectedStickerIdx);
                            double ox = originX(), oy = originY();
                            double rx = ox + sp.x * canvasScale, ry = oy + sp.y * canvasScale;
                            double rw = sp.img.getWidth() * canvasScale, rh = sp.img.getHeight() * canvasScale;
                            double[][] corners = { { rx, ry }, { rx + rw, ry }, { rx, ry + rh }, { rx + rw, ry + rh } };
                            for (int c = 0; c < 4; c++) {
                                if (Math.abs(e.getX() - corners[c][0]) <= 9 && Math.abs(e.getY() - corners[c][1]) <= 9) {
                                    resizeIdx = selectedStickerIdx;
                                    resizeCorner = c;
                                    resizeStartRect = new Rectangle(sp.x, sp.y, sp.img.getWidth(), sp.img.getHeight());
                                    resizeOrigImg = sp.img;
                                    resizeOrigPolys = sp.polys;
                                    return;
                                }
                            }
                        }
                        selectedStickerIdx = -1;
                        for (int i = list.size() - 1; i >= 0; i--) {
                            StickerEngine.Placement p = list.get(i);
                            if (sx >= p.x && sx <= p.x + p.img.getWidth() && sy >= p.y
                                    && sy <= p.y + p.img.getHeight()) {
                                selectedStickerIdx = i;
                                if ("Manual (Drag)".equals(placementMode) && !manualPlacements.isEmpty()
                                        && !lockedStickerIndices.contains(i)) {
                                    dragIdx = i;
                                    grabDx = sx - p.x;
                                    grabDy = sy - p.y;
                                }
                                break;
                            }
                        }
                        if (selectedStickerIdx == -1) {
                            panStart = e.getPoint();
                        }
                        syncPosInspector();
                        refreshLayersPanel();
                        repaint();
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (panStart != null) {
                        panX += e.getX() - panStart.x;
                        panY += e.getY() - panStart.y;
                        panStart = e.getPoint();
                        repaint();
                        return;
                    }
                    if (resizeIdx >= 0 && resizeStartRect != null && resizeIdx < currentPagePlacements().size()) {
                        StickerEngine.Placement p = currentPagePlacements().get(resizeIdx);
                        double sx = (e.getX() - originX()) / canvasScale;
                        double minSize = Math.max(40.0, StickerEngine.mmToPx(10.0, engine.dpi));
                        double aspect = (double) resizeStartRect.width / Math.max(1, resizeStartRect.height);
                        double newW = switch (resizeCorner) {
                            case 0, 2 -> (resizeStartRect.x + resizeStartRect.width) - sx;
                            default -> sx - resizeStartRect.x;
                        };
                        newW = Math.max(minSize, Math.min(pageW, newW));
                        double newH = Math.max(minSize, newW / Math.max(0.05, aspect));
                        int nw = (int) Math.round(newW), nh = (int) Math.round(newH);
                        int nx = (resizeCorner == 0 || resizeCorner == 2)
                                ? resizeStartRect.x + resizeStartRect.width - nw : resizeStartRect.x;
                        int ny = (resizeCorner == 0 || resizeCorner == 1)
                                ? resizeStartRect.y + resizeStartRect.height - nh : resizeStartRect.y;
                        p.x = Math.max(0, Math.min(pageW - nw, nx));
                        p.y = Math.max(0, Math.min(pageH - nh, ny));
                        double fx = (double) nw / Math.max(1, resizeOrigImg.getWidth());
                        double fy = (double) nh / Math.max(1, resizeOrigImg.getHeight());
                        BufferedImage scaled = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
                        Graphics2D sg = scaled.createGraphics();
                        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        sg.drawImage(resizeOrigImg, 0, 0, nw, nh, null);
                        sg.dispose();
                        List<List<Point2D.Double>> sp = new ArrayList<>(resizeOrigPolys.size());
                        for (List<Point2D.Double> poly : resizeOrigPolys) {
                            List<Point2D.Double> np = new ArrayList<>(poly.size());
                            for (Point2D.Double pt : poly) np.add(new Point2D.Double(pt.x * fx, pt.y * fy));
                            sp.add(np);
                        }
                        p.img = scaled;
                        p.polys = sp;
                        setStatus(String.format(Locale.US, "Resizing sticker: %.1f × %.1f mm",
                                StickerEngine.pxToMm(nw, engine.dpi), StickerEngine.pxToMm(nh, engine.dpi)), StudioTheme.CYAN);
                        repaint();
                        return;
                    }
                    if (dragIdx >= 0) {
                        StickerEngine.Placement p = manualPlacements.get(dragIdx);
                        double sx = (e.getX() - originX()) / canvasScale;
                        double sy = (e.getY() - originY()) / canvasScale;
                        int nx = Math.max(0, Math.min(pageW - p.img.getWidth(), (int) Math.round(sx - grabDx)));
                        int ny = Math.max(0, Math.min(pageH - p.img.getHeight(), (int) Math.round(sy - grabDy)));
                        // Smart Snap-to-Guide lines (sheet center + other sticker edges/centers)
                        int snapPx = Math.max(12, (int) Math.round(8.0 / Math.max(0.05, canvasScale)));
                        snapGuideX = null;
                        snapGuideY = null;
                        int cx = nx + p.img.getWidth() / 2;
                        int cy = ny + p.img.getHeight() / 2;
                        if (Math.abs(cx - pageW / 2) <= snapPx) {
                            nx = pageW / 2 - p.img.getWidth() / 2;
                            snapGuideX = pageW / 2;
                        }
                        if (Math.abs(cy - pageH / 2) <= snapPx) {
                            ny = pageH / 2 - p.img.getHeight() / 2;
                            snapGuideY = pageH / 2;
                        }
                        for (int i = 0; i < manualPlacements.size(); i++) {
                            if (i == dragIdx) continue;
                            StickerEngine.Placement o = manualPlacements.get(i);
                            if (snapGuideX == null && Math.abs(nx - o.x) <= snapPx) { nx = o.x; snapGuideX = o.x; }
                            if (snapGuideY == null && Math.abs(ny - o.y) <= snapPx) { ny = o.y; snapGuideY = o.y; }
                        }
                        p.x = nx;
                        p.y = ny;
                        repaint();
                    }
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    panStart = null;
                    snapGuideX = null;
                    snapGuideY = null;
                    if (resizeIdx >= 0) {
                        resizeIdx = -1;
                        resizeCorner = -1;
                        resizeStartRect = null;
                        resizeOrigImg = null;
                        resizeOrigPolys = null;
                        rebuildCurrentSheet(currentPagePlacements());
                        markDirty();
                        setStatus("Resized sticker — cutlines updated", StudioTheme.SUCCESS);
                        return;
                    }
                    if (dragIdx >= 0) {
                        dragIdx = -1;
                        String preset = (String) cmbPreset.getSelectedItem();
                        double[] custom = "Custom".equals(preset)
                                ? new double[] { ((Number) spnCustomW.getValue()).doubleValue(),
                                        ((Number) spnCustomH.getValue()).doubleValue() }
                                : null;
                        StickerEngine.SheetPage page = engine.composeManualSheet(manualPlacements, preset, custom,
                                ((Number) spnMargin.getValue()).doubleValue(), chkRegMarks.isSelected());
                        multiPages = new ArrayList<>(Collections.singletonList(page));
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

        private void showCanvasContextMenu(int x, int y) {
            JPopupMenu menu = new JPopupMenu();
            menu.setBackground(StudioTheme.BG_CARD);
            menu.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1));
            menu.add(styledMenuItem("Add Photos (Ctrl+O)", IconKind.PLUS, e -> openFiles()));
            menu.add(styledMenuItem("Edit Canvas Size…", IconKind.LAYERS, e -> openCanvasSizeDialog()));
            menu.addSeparator();
            menu.add(styledMenuItem("Auto-Align Cutlines", IconKind.ALIGN, e -> autoAlignCurrentPage()));
            menu.add(styledMenuItem("Fill Empty Space", IconKind.FILL, e -> fillCurrentPageSpace()));
            menu.add(styledMenuItem("Zoom In (Ctrl++)", IconKind.ZOOM_IN, e -> setZoomCentered(canvasScale * 1.25)));
            menu.add(styledMenuItem("Zoom Out (Ctrl+-)", IconKind.ZOOM_OUT, e -> setZoomCentered(canvasScale / 1.25)));
            menu.add(styledMenuItem("Zoom 100% (Ctrl+1)", IconKind.FIT, e -> setZoomCentered(1.0)));
            menu.add(styledMenuItem("Zoom Fit (Ctrl+0)", IconKind.FIT, e -> zoomFit()));
            menu.addSeparator();
            menu.add(styledMenuItem("Export All (ZIP)", IconKind.DOWNLOAD, e -> exportZip()));
            menu.show(this, x, y);
        }

        private void showStickerContextMenu(int x, int y) {
            JPopupMenu menu = new JPopupMenu();
            menu.setBackground(StudioTheme.BG_CARD);
            menu.setBorder(BorderFactory.createLineBorder(StudioTheme.BORDER_STRONG, 1));
            List<StickerEngine.Placement> list = currentPagePlacements();
            if (selectedStickerIdx >= 0 && selectedStickerIdx < list.size()) {
                int photoIdx = resolvePhotoIdxFromPlacement(list.get(selectedStickerIdx).sourceIdx);
                if (photoIdx >= 0) {
                    PhotoItem pi = loadedPhotos.get(photoIdx);
                    if (isEditableItem(pi)) {
                        menu.add(styledMenuItem(editLabelFor(pi), IconKind.SLIDERS, e -> editPhotoItem(photoIdx)));
                        menu.addSeparator();
                    }
                }
            }
            menu.add(styledMenuItem("Flip Horizontally (F)", IconKind.FLIP_H, e -> flipSelectedSticker(true, false)));
            menu.add(styledMenuItem("Flip Vertically (V)", IconKind.FLIP_V, e -> flipSelectedSticker(false, true)));
            menu.add(styledMenuItem("Rotate 90° (R)", IconKind.ROTATE, e -> rotateSelectedSticker()));
            menu.addSeparator();
            menu.add(styledMenuItem("Duplicate Sticker (Ctrl+D)", IconKind.COPY, e -> duplicateSelectedSticker()));
            menu.add(styledMenuItem("Remove Sticker (Del)", IconKind.TRASH, e -> deleteSelectedSticker()));
            menu.show(this, x, y);
        }

        private JMenuItem styledMenuItem(String text, IconKind icon, ActionListener al) {
            JMenuItem mi = new JMenuItem(text, new VectorIcon(icon, 14, StudioTheme.TEXT_PRIMARY));
            mi.setFont(StudioTheme.FONT_SMALL_BOLD);
            mi.setForeground(StudioTheme.TEXT_PRIMARY);
            mi.setBackground(StudioTheme.BG_CARD);
            mi.setBorder(new EmptyBorder(6, 10, 6, 14));
            mi.addActionListener(al);
            return mi;
        }

        private Rectangle dropZoneBounds() {
            int w = Math.min(440, getWidth() - 80);
            int h = 230;
            return new Rectangle((getWidth() - w) / 2, (getHeight() - h) / 2, w, h);
        }

        private double originX() {
            return previewImg == null ? getWidth() / 2.0
                    : (getWidth() - previewImg.getWidth() * canvasScale) / 2.0 + panX;
        }

        private double originY() {
            return previewImg == null ? getHeight() / 2.0
                    : (getHeight() - previewImg.getHeight() * canvasScale) / 2.0 + panY;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            StudioTheme.enableAA(g2);

            // Clean neutral pasteboard (like Illustrator / Affinity Designer)
            g2.setColor(StudioTheme.BG_CANVAS);
            g2.fillRect(0, 0, getWidth(), getHeight());

            if (previewImg == null) {
                paintEmptyState(g2);
                g2.dispose();
                return;
            }
            setCursor(Cursor.getPredefinedCursor(
                    dragIdx >= 0 || panStart != null ? Cursor.MOVE_CURSOR : Cursor.DEFAULT_CURSOR));

            int ox = (int) Math.round(originX());
            int oy = (int) Math.round(originY());
            int dw = (int) Math.round(previewImg.getWidth() * canvasScale);
            int dh = (int) Math.round(previewImg.getHeight() * canvasScale);

            // Realistic soft sheet shadow
            for (int i = 4; i >= 1; i--) {
                g2.setColor(new Color(0, 0, 0, 26));
                g2.fillRoundRect(ox - i * 2, oy + i * 2, dw + i * 4, dh + i * 4, 8, 8);
            }

            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(previewImg, ox, oy, dw, dh, null);
            // Custom cutline preview color overlay (when changed from default Magenta)
            if (!"Magenta".equals(cmbCutColor != null ? cmbCutColor.getSelectedItem() : "Magenta")
                    && sheetPolys != null && !sheetPolys.isEmpty()) {
                g2.setColor(cutlinePreviewColor);
                g2.setStroke(new BasicStroke(Math.max(1.2f, (float) (2.0 * canvasScale))));
                for (List<Point2D.Double> poly : sheetPolys) {
                    if (poly.size() < 2) continue;
                    java.awt.geom.Path2D path = new java.awt.geom.Path2D.Double();
                    path.moveTo(ox + poly.get(0).x * canvasScale, oy + poly.get(0).y * canvasScale);
                    for (int i = 1; i < poly.size(); i++) {
                        path.lineTo(ox + poly.get(i).x * canvasScale, oy + poly.get(i).y * canvasScale);
                    }
                    path.closePath();
                    g2.draw(path);
                }
            }
            StudioExtras.paintFinishOverlay(g2, ox, oy, dw, dh, finishMode);
            // Snap-to-Guide alignment lines during manual drag
            if (snapGuideX != null) {
                int gx = (int) Math.round(ox + snapGuideX * canvasScale);
                g2.setColor(StudioTheme.ACCENT);
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 4f}, 0f));
                g2.drawLine(gx, oy, gx, oy + dh);
            }
            if (snapGuideY != null) {
                int gy = (int) Math.round(oy + snapGuideY * canvasScale);
                g2.setColor(StudioTheme.ACCENT);
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 4f}, 0f));
                g2.drawLine(ox, gy, ox + dw, gy);
            }
            g2.setColor(StudioTheme.BORDER_STRONG);
            g2.setStroke(new BasicStroke(1f));
            g2.drawRect(ox, oy, dw, dh);

            // Subtle print-safe margin guide (like Illustrator / Silhouette Studio)
            if (chkSheetMode.isSelected() && pageW > 0 && pageH > 0) {
                double marginMm = ((Number) spnMargin.getValue()).doubleValue();
                double mmW = StickerEngine.pxToMm(pageW, engine.dpi);
                double mmH = StickerEngine.pxToMm(pageH, engine.dpi);
                int mx = (int) Math.round(dw * (marginMm / Math.max(1.0, mmW)));
                int my = (int) Math.round(dh * (marginMm / Math.max(1.0, mmH)));
                if (dw - mx * 2 > 16 && dh - my * 2 > 16) {
                    g2.setColor(new Color(38, 128, 235, 90));
                    g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                            10f, new float[] { 4f, 4f }, 0f));
                    g2.drawRect(ox + mx, oy + my, dw - mx * 2, dh - my * 2);
                }
            }

            // Selected sticker highlight box with corner handles
            List<StickerEngine.Placement> list = currentPagePlacements();
            int highlightIdx = dragIdx >= 0 ? dragIdx : selectedStickerIdx;
            if (highlightIdx >= 0 && highlightIdx < list.size()) {
                StickerEngine.Placement p = list.get(highlightIdx);
                int rx = (int) Math.round(ox + p.x * canvasScale);
                int ry = (int) Math.round(oy + p.y * canvasScale);
                int rw = (int) Math.round(p.img.getWidth() * canvasScale);
                int rh = (int) Math.round(p.img.getHeight() * canvasScale);

                g2.setColor(StudioTheme.CYAN);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                        new float[] { 6f, 4f }, 0f));
                g2.drawRect(rx, ry, rw, rh);

                g2.setStroke(new BasicStroke(1.5f));
                int hs = 7;
                int[][] corners = { { rx, ry }, { rx + rw, ry }, { rx, ry + rh }, { rx + rw, ry + rh } };
                for (int[] c : corners) {
                    g2.setColor(Color.WHITE);
                    g2.fillRect(c[0] - hs / 2, c[1] - hs / 2, hs, hs);
                    g2.setColor(StudioTheme.CYAN);
                    g2.drawRect(c[0] - hs / 2, c[1] - hs / 2, hs, hs);
                }
            }
            paintRulers(g2, ox, oy, dw, dh);
            g2.dispose();
        }

        private void paintRulers(Graphics2D g2, int ox, int oy, int dw, int dh) {
            if (pageW <= 0 || pageH <= 0)
                return;
            int rulerSize = 20;
            double mmW = StickerEngine.pxToMm(pageW, engine.dpi);
            double mmH = StickerEngine.pxToMm(pageH, engine.dpi);
            double pxPerMm = dw / Math.max(1.0, mmW);
            int stepMm = pxPerMm < 1.2 ? 50 : (pxPerMm < 2.6 ? 20 : 10);

            // Neutral graphite ruler bars
            g2.setColor(new Color(38, 38, 38));
            g2.fillRect(0, 0, getWidth(), rulerSize);
            g2.fillRect(0, 0, rulerSize, getHeight());
            g2.setColor(StudioTheme.BORDER);
            g2.drawLine(0, rulerSize, getWidth(), rulerSize);
            g2.drawLine(rulerSize, 0, rulerSize, getHeight());

            g2.setFont(StudioTheme.font(Font.PLAIN, 9f));
            for (int m = 0; m <= (int) Math.ceil(mmW); m += stepMm) {
                int x = (int) Math.round(ox + m * pxPerMm);
                if (x < rulerSize || x > getWidth())
                    continue;
                g2.setColor(StudioTheme.BORDER_STRONG);
                g2.drawLine(x, rulerSize - 6, x, rulerSize);
                g2.setColor(StudioTheme.TEXT_MUTED);
                g2.drawString(String.valueOf(m), x + 2, 11);
            }
            for (int m = 0; m <= (int) Math.ceil(mmH); m += stepMm) {
                int y = (int) Math.round(oy + m * (dh / Math.max(1.0, mmH)));
                if (y < rulerSize || y > getHeight())
                    continue;
                g2.setColor(StudioTheme.BORDER_STRONG);
                g2.drawLine(rulerSize - 6, y, rulerSize, y);
                g2.setColor(StudioTheme.TEXT_MUTED);
                g2.drawString(String.valueOf(m), 2, y + 10);
            }
            g2.setColor(StudioTheme.BG_SHELL);
            g2.fillRect(0, 0, rulerSize, rulerSize);
            g2.setColor(StudioTheme.TEXT_MUTED);
            g2.setFont(StudioTheme.font(Font.BOLD, 8f));
            g2.drawString("mm", 2, 13);
        }

        private void paintEmptyState(Graphics2D g2) {
            Rectangle r = dropZoneBounds();
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            // Restrained, editorial empty state (no glowing neon circles)
            g2.setColor(dragHover ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_PANEL);
            g2.fill(new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 4, 4));

            g2.setColor(dragHover ? StudioTheme.ACCENT : StudioTheme.BORDER_STRONG);
            g2.setStroke(new BasicStroke(1f));
            g2.draw(new RoundRectangle2D.Float(r.x + 0.5f, r.y + 0.5f, r.width - 1f, r.height - 1f, 4, 4));

            int cx = r.x + r.width / 2;
            int iy = r.y + 48;
            new VectorIcon(IconKind.UPLOAD, 28, dragHover ? StudioTheme.ACCENT_HOVER : StudioTheme.TEXT_MUTED)
                    .paintIcon(this, g2, cx - 14, iy);

            g2.setFont(StudioTheme.font(Font.BOLD, 15f));
            g2.setColor(StudioTheme.TEXT_PRIMARY);
            String title = dragHover ? "Drop files to import" : "No document open";
            int tw = g2.getFontMetrics().stringWidth(title);
            g2.drawString(title, cx - tw / 2, iy + 58);

            g2.setFont(StudioTheme.FONT_SMALL);
            g2.setColor(StudioTheme.TEXT_MUTED);
            String sub = "Open or drag PNG, JPG, WEBP, or BMP artwork";
            int sw = g2.getFontMetrics().stringWidth(sub);
            g2.drawString(sub, cx - sw / 2, iy + 80);

            int bw = 128, bh = 30;
            int bx = cx - bw / 2, by = iy + 104;
            g2.setColor(StudioTheme.ACCENT);
            g2.fill(new RoundRectangle2D.Float(bx, by, bw, bh, 4, 4));
            g2.setColor(Color.WHITE);
            g2.setFont(StudioTheme.FONT_SMALL_BOLD);
            String btnTxt = "Open Images…";
            int btw = g2.getFontMetrics().stringWidth(btnTxt);
            g2.drawString(btnTxt, cx - btw / 2, by + 19);
        }
    }

    // ── Control Builders ─────────────────────────────────────────────
    private JComponent toolbarDivider() {
        JPanel d = new JPanel();
        d.setPreferredSize(new Dimension(1, 18));
        d.setBackground(StudioTheme.BORDER_STRONG);
        return d;
    }

    private StudioButton iconBtn(IconKind icon, String tooltip) {
        StudioButton b = new StudioButton("", icon, ButtonVariant.GHOST);
        b.setPreferredSize(new Dimension(28, 28));
        b.setMargin(new Insets(0, 0, 0, 0));
        b.setToolTipText(tooltip);
        b.getAccessibleContext().setAccessibleName(tooltip);
        return b;
    }

    private JComboBox<String> addCombo(JPanel parent, String label, String[] items, String def) {
        JComboBox<String> c = StudioTheme.createComboBox(items, def);
        c.setPreferredSize(new Dimension(118, 27));
        c.addActionListener(e -> runProcessing());
        parent.add(StudioTheme.formRow(label, c));
        parent.add(Box.createVerticalStrut(5));
        return c;
    }

    private JSpinner addSpinner(JPanel parent, String label, double val, double min, double max, double step) {
        JSpinner s = StudioTheme.createSpinner(val, min, max, step);
        s.setPreferredSize(new Dimension(84, 27));
        s.addChangeListener(e -> runProcessing());
        parent.add(StudioTheme.formRow(label, s));
        parent.add(Box.createVerticalStrut(5));
        return s;
    }

    private StudioToggle addToggle(JPanel parent, String label, boolean def) {
        StudioToggle t = new StudioToggle(label, def);
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        t.addActionListener(e -> runProcessing());
        parent.add(t);
        return t;
    }

    // ── Persistent User Preferences (Encrypted Local File — no Windows Registry
    // errors) ──
    private static final File PREFS_FILE = new File(new File(System.getProperty("user.home"), ".sticker_studio_pro"),
            "prefs.enc");

    private static double clampDouble(String val, double def, double min, double max) {
        try {
            double d = Double.parseDouble(val);
            return Math.max(min, Math.min(max, d));
        } catch (Exception e) {
            return def;
        }
    }

    private void loadPreferences() {
        if (!PREFS_FILE.isFile())
            return;
        try {
            byte[] dec = SecurityGuard.decrypt(Files.readAllBytes(PREFS_FILE.toPath()));
            Properties p = new Properties();
            try (ByteArrayInputStream bis = new ByteArrayInputStream(dec)) {
                p.load(bis);
            }
            syncingCanvasSize = true;
            cmbPreset.setSelectedItem(p.getProperty("pagePreset", "A4"));
            spnCustomW.setValue(clampDouble(p.getProperty("canvasW"), 210.0, 50.0, 2000.0));
            spnCustomH.setValue(clampDouble(p.getProperty("canvasH"), 297.0, 50.0, 2000.0));
            cmbDpi.setSelectedItem(p.getProperty("dpi", "300 DPI"));
            spnOffset.setValue(clampDouble(p.getProperty("offset"), 2.0, 0.0, 15.0));
            spnSmooth.setValue(clampDouble(p.getProperty("smooth"), 0.2, 0.05, 2.0));
            spnBleed.setValue(clampDouble(p.getProperty("bleed"), 0.0, 0.0, 5.0));
            cmbJoin.setSelectedItem(p.getProperty("join", "round"));
            spnSpacing.setValue(clampDouble(p.getProperty("spacing"), 5.0, 1.0, 30.0));
            spnMargin.setValue(clampDouble(p.getProperty("margin"), 10.0, 2.0, 40.0));
            chkRegMarks.setSelected(Boolean.parseBoolean(p.getProperty("regMarks", "true")));
            chkAutoRotate.setSelected(Boolean.parseBoolean(p.getProperty("autoRotate", "true")));
            chkFillSpace.setSelected(Boolean.parseBoolean(p.getProperty("fillSpace", "true")));
            syncingCanvasSize = false;
        } catch (Exception ignored) {
            syncingCanvasSize = false;
        }
    }

    private void savePreferences() {
        try {
            PREFS_FILE.getParentFile().mkdirs();
            Properties p = new Properties();
            p.setProperty("pagePreset", String.valueOf(cmbPreset.getSelectedItem()));
            p.setProperty("canvasW", String.valueOf(((Number) spnCustomW.getValue()).doubleValue()));
            p.setProperty("canvasH", String.valueOf(((Number) spnCustomH.getValue()).doubleValue()));
            p.setProperty("dpi", String.valueOf(cmbDpi.getSelectedItem()));
            p.setProperty("offset", String.valueOf(((Number) spnOffset.getValue()).doubleValue()));
            p.setProperty("smooth", String.valueOf(((Number) spnSmooth.getValue()).doubleValue()));
            p.setProperty("bleed", String.valueOf(((Number) spnBleed.getValue()).doubleValue()));
            p.setProperty("join", String.valueOf(cmbJoin.getSelectedItem()));
            p.setProperty("spacing", String.valueOf(((Number) spnSpacing.getValue()).doubleValue()));
            p.setProperty("margin", String.valueOf(((Number) spnMargin.getValue()).doubleValue()));
            p.setProperty("regMarks", String.valueOf(chkRegMarks.isSelected()));
            p.setProperty("autoRotate", String.valueOf(chkAutoRotate.isSelected()));
            p.setProperty("fillSpace", String.valueOf(chkFillSpace.isSelected()));
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            p.store(bos, "Sticker Studio Pro Preferences");
            Files.write(PREFS_FILE.toPath(), SecurityGuard.encrypt(bos.toByteArray()));
        } catch (Exception ignored) {
        }
    }

    // ── Live Font Auto-Watcher (detects newly installed PC fonts) ────
    private void initFontWatcher() {
        // Initial background scan so startup stays instantaneous
        new Thread(() -> {
            List<String> loaded = StudioTheme.scanAndRegisterNewFonts();
            if (!loaded.isEmpty()) {
                SwingUtilities.invokeLater(() ->
                        setStatus("Loaded " + loaded.size() + " additional font(s) from system", StudioTheme.CYAN));
            }
        }, "ssp-font-init").start();

        // Poll every 5 seconds for newly installed fonts while the app is open
        javax.swing.Timer fontTimer = new javax.swing.Timer(5000, e -> new Thread(() -> {
            List<String> newlyAdded = StudioTheme.scanAndRegisterNewFonts();
            if (!newlyAdded.isEmpty()) {
                String preview = String.join(", ", newlyAdded.subList(0, Math.min(3, newlyAdded.size())));
                if (newlyAdded.size() > 3) preview += " (+" + (newlyAdded.size() - 3) + " more)";
                final String msg = "New font(s) detected & loaded: " + preview;
                SwingUtilities.invokeLater(() -> {
                    setStatus(msg, StudioTheme.SUCCESS);
                    JOptionPane.showMessageDialog(this,
                            msg + "\n\nThey are now available immediately in Text, Curved Text, and Batch Labels.",
                            "Fonts Updated Automatically", JOptionPane.INFORMATION_MESSAGE);
                });
            }
        }, "ssp-font-watch").start());
        fontTimer.start();
    }

    // ── Auto-Save & Save-Before-Close ────────────────────────────────
    private void initAutoSave() {
        autoSaveTimer = new javax.swing.Timer(3000, e -> {
            if (autoSaveEnabled && dirty) {
                runSaveSnapshot(true);
            }
        });
        autoSaveTimer.setRepeats(false);
    }

    private void markDirty() {
        dirty = true;
        if (autoSaveEnabled && autoSaveTimer != null) {
            autoSaveTimer.restart();
        }
    }

    private void toggleAutoSave() {
        autoSaveEnabled = !autoSaveEnabled;
        if (btnAutoSave != null) {
            btnAutoSave.setVariant(autoSaveEnabled ? ButtonVariant.ACCENT_SOFT : ButtonVariant.GHOST);
            btnAutoSave.setToolTipText(autoSaveEnabled
                    ? "Auto-Save: ON — Click or press Ctrl+Shift+A to toggle"
                    : "Auto-Save: OFF — Click or press Ctrl+Shift+A to toggle");
        }
        setStatus("Auto-Save " + (autoSaveEnabled ? "enabled (Ctrl+Shift+A)" : "paused"),
                autoSaveEnabled ? StudioTheme.SUCCESS : StudioTheme.TEXT_MUTED);
        if (autoSaveEnabled && dirty && autoSaveTimer != null)
            autoSaveTimer.restart();
    }

    private void performManualSave() {
        if (loadedPhotos.isEmpty() || previewImg == null) {
            savePreferences();
            dirty = false;
            setStatus("Settings saved", StudioTheme.SUCCESS);
            return;
        }
        File f = promptSaveFile(outputDir, "saved_sheet", "PNG Snapshot", "png");
        if (f == null) return;
        savePreferences();
        try {
            engine.exportPngPreview(previewImg, f);
            dirty = false;
            setStatus("Saved: " + f.getName(), StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Save failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void runSaveSnapshot(boolean isAuto) {
        savePreferences();
        try {
            if (previewImg != null && !loadedPhotos.isEmpty()) {
                File snap = new File(outputDir, isAuto ? "autosave_sheet.png" : "saved_sheet.png");
                engine.exportPngPreview(previewImg, snap);
                if (isAuto) {
                    RECOVERY_FILE.getParentFile().mkdirs();
                    Properties rs = new Properties();
                    rs.setProperty("pagePreset", String.valueOf(cmbPreset.getSelectedItem()));
                    rs.setProperty("canvasW", String.valueOf(((Number) spnCustomW.getValue()).doubleValue()));
                    rs.setProperty("canvasH", String.valueOf(((Number) spnCustomH.getValue()).doubleValue()));
                    rs.setProperty("dpi", String.valueOf(cmbDpi.getSelectedItem()));
                    rs.setProperty("offset", String.valueOf(((Number) spnOffset.getValue()).doubleValue()));
                    rs.setProperty("spacing", String.valueOf(((Number) spnSpacing.getValue()).doubleValue()));
                    rs.setProperty("margin", String.valueOf(((Number) spnMargin.getValue()).doubleValue()));
                    StudioExtras.saveEncryptedProject(RECOVERY_FILE, loadedPhotos, rs);
                }
            }
            dirty = false;
            String ts = new java.text.SimpleDateFormat("h:mm a").format(new Date());
            setStatus((isAuto ? "Auto-saved · " : "Saved · ") + ts, StudioTheme.SUCCESS);
        } catch (Exception ex) {
            setStatus("Save failed: " + ex.getMessage(), StudioTheme.DANGER);
        }
    }

    private void handleWindowClosing() {
        if (autoSaveTimer != null) autoSaveTimer.stop();
        if (loadedPhotos.isEmpty()) {
            savePreferences();
            dispose();
            System.exit(0);
            return;
        }
        if (autoSaveEnabled) {
            runSaveSnapshot(true);
        }
        JDialog dlg = new JDialog(this, "Save Before Closing", true);
        dlg.getContentPane().setBackground(StudioTheme.BG_PANEL);
        dlg.setLayout(new BorderLayout(0, 14));
        ((JPanel) dlg.getContentPane()).setBorder(new EmptyBorder(20, 22, 16, 22));

        JPanel head = new JPanel(new GridLayout(2, 1, 0, 3));
        head.setOpaque(false);
        JLabel t = new JLabel("Save your sticker sheet before closing?");
        t.setFont(StudioTheme.FONT_TITLE);
        t.setForeground(StudioTheme.TEXT_PRIMARY);
        JLabel s = new JLabel(autoSaveEnabled
                ? "Auto-Save backup is saved. Export to PDF, PNG, SVG, DXF, or ZIP before exiting?"
                : "You have loaded photos. Save your sheet before closing?");
        s.setFont(StudioTheme.FONT_SMALL);
        s.setForeground(StudioTheme.TEXT_SECONDARY);
        head.add(t);
        head.add(s);

        final int[] action = { 3 }; // 0=saveAs, 1=quickSaveExit, 2=exitNoSave, 3=cancel
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);

        StudioButton bCancel = new StudioButton("Cancel", null, ButtonVariant.GHOST);
        bCancel.addActionListener(e -> { action[0] = 3; dlg.dispose(); });
        StudioButton bExit = new StudioButton("Exit", null, ButtonVariant.SECONDARY);
        bExit.addActionListener(e -> { action[0] = 2; dlg.dispose(); });
        StudioButton bQuick = new StudioButton("Save & Exit", IconKind.SAVE, ButtonVariant.SECONDARY);
        bQuick.addActionListener(e -> { action[0] = 1; dlg.dispose(); });
        StudioButton bSaveAs = new StudioButton("Save As…", IconKind.DOWNLOAD, ButtonVariant.PRIMARY);
        bSaveAs.addActionListener(e -> { action[0] = 0; dlg.dispose(); });

        btns.add(bCancel);
        btns.add(bExit);
        btns.add(bQuick);
        btns.add(bSaveAs);

        dlg.add(head, BorderLayout.NORTH);
        dlg.add(btns, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);

        switch (action[0]) {
            case 0 -> {
                openSaveAsDialog();
                savePreferences();
                dispose();
                System.exit(0);
            }
            case 1 -> {
                runSaveSnapshot(false);
                dispose();
                System.exit(0);
            }
            case 2 -> {
                savePreferences();
                dispose();
                System.exit(0);
            }
            default -> { /* Cancel — keep app open */ }
        }
    }

    // ── Splash Screen ────────────────────────────────────────────────
    private static JWindow showSplash() {
        JWindow splash = new JWindow();
        JPanel panel = new JPanel(new BorderLayout(14, 10));
        panel.setBackground(StudioTheme.BG_SHELL);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.ACCENT, 1),
                new EmptyBorder(22, 28, 22, 28)));
        try {
            File iconFile = new File("static/app_icon.png");
            if (iconFile.exists()) {
                Image img = javax.imageio.ImageIO.read(iconFile).getScaledInstance(56, 56, Image.SCALE_SMOOTH);
                panel.add(new JLabel(new ImageIcon(img)), BorderLayout.WEST);
            }
        } catch (Exception ignored) {
        }
        JPanel txt = new JPanel(new GridLayout(2, 1, 0, 4));
        txt.setOpaque(false);
        JLabel t1 = new JLabel("Sticker Studio Pro v" + APP_VERSION);
        t1.setForeground(StudioTheme.TEXT_PRIMARY);
        t1.setFont(StudioTheme.font(Font.BOLD, 17f));
        JLabel t2 = new JLabel("Initializing Die-Cut Contour Engine…");
        t2.setForeground(StudioTheme.CYAN);
        t2.setFont(StudioTheme.FONT_SMALL);
        txt.add(t1);
        txt.add(t2);
        panel.add(txt, BorderLayout.CENTER);
        splash.setContentPane(panel);
        splash.pack();
        splash.setLocationRelativeTo(null);
        splash.setVisible(true);
        return splash;
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        if (!SecurityGuard.verifyPackagedJarIntegrity()) {
            JOptionPane.showMessageDialog(null,
                    "Integrity check failed!\n\nThe application JAR does not match its SHA-256 checksum.\n"
                            + "It may have been modified or corrupted. Please re-download from a trusted source.",
                    "Security Integrity Warning", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }
        SwingUtilities.invokeLater(() -> {
            JWindow splash = showSplash();
            StickerStudioApp app = new StickerStudioApp();
            app.setExtendedState(JFrame.MAXIMIZED_BOTH);
            app.setVisible(true);
            app.toFront();
            app.requestFocus();
            splash.dispose();
        });
    }
}
