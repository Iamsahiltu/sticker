package sticker;

import sticker.StudioTheme.*;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Production dark-studio image picker replacing the legacy AWT FileDialog.
 * Features: real image thumbnail grid, list view, live search, format filter,
 * quick-access sidebar, right-hand preview pane, multi-select, and async thumbnails.
 */
@SuppressWarnings("serial")
public class StudioImagePicker extends JDialog {
    private static final Set<String> IMG_EXTS = Set.of("png", "jpg", "jpeg", "webp", "bmp", "gif", "tif", "tiff");
    private static File lastDir = new File(".");

    private File currentDir;
    private File[] result = new File[0];
    private String activeFilter = "ALL";
    private String sortMode = "Name A–Z";
    private boolean gridMode = true;
    private String searchQuery = "";

    private final List<File> displayedEntries = new ArrayList<>();
    private final Set<File> selectedFiles = new LinkedHashSet<>();
    private final Map<String, BufferedImage> thumbCache = new ConcurrentHashMap<>();
    private final Map<String, String> metaCache = new ConcurrentHashMap<>();
    private final Map<String, String[]> detailCache = new ConcurrentHashMap<>();
    private final Map<String, String> folderCountCache = new ConcurrentHashMap<>();
    private final ExecutorService thumbPool = Executors.newVirtualThreadPerTaskExecutor();
    private final Deque<File> history = new ArrayDeque<>();
    private final AtomicInteger loadGen = new AtomicInteger(0);

    private JTextField txtPath, txtSearch;
    private JPanel gridPanel;
    private JScrollPane scrollPane;
    private JLabel lblCount, lblFolderStats, lblEmpty;
    private StudioButton btnOpen, btnBack, btnUp, btnSelectAll;
    private JPanel previewPane;
    private JLabel lblPrevName, lblPrevMeta, lblPrevBadge;
    private JLabel valFormat, valDims, valPrintMm, valAlpha, valSize, valModified;
    private int currentFolderCount = 0;
    private int currentImageCount = 0;
    private BufferedImage previewImg;
    private File previewFile;
    private int lastClickIdx = -1;
    private StudioSegmentedControl segView;
    private final List<StudioButton> filterBtns = new ArrayList<>();
    private final Map<StudioButton, File> placeButtons = new LinkedHashMap<>();
    private static final Set<String> IGNORED_SYS_DIRS = Set.of(
            "my music", "my pictures", "my videos", "$recycle.bin", "system volume information", "recovery"
    );

    public static File[] showOpenDialog(Frame owner, String title) {
        StudioImagePicker dlg = new StudioImagePicker(owner, title);
        dlg.setVisible(true);
        return dlg.result;
    }

    private StudioImagePicker(Frame owner, String title) {
        super(owner, title, true);
        currentDir = (lastDir != null && lastDir.isDirectory()) ? lastDir : new File(".");
        try { currentDir = currentDir.getCanonicalFile(); } catch (Exception ignored) {}

        setSize(1060, 680);
        setMinimumSize(new Dimension(860, 540));
        getContentPane().setBackground(StudioTheme.BG_CANVAS);
        setLayout(new BorderLayout());

        add(buildTopBar(), BorderLayout.NORTH);
        add(buildPlacesSidebar(), BorderLayout.WEST);
        add(buildCenterArea(), BorderLayout.CENTER);
        add(buildPreviewPane(), BorderLayout.EAST);
        add(buildFooter(), BorderLayout.SOUTH);

        bindKeys();
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { thumbPool.shutdownNow(); }
        });

        loadDirectory(currentDir, false);
        setLocationRelativeTo(owner);
    }

    private void bindKeys() {
        JRootPane root = getRootPane();
        InputMap im = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = root.getActionMap();
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        am.put("cancel", new AbstractAction() { public void actionPerformed(ActionEvent e) { dispose(); } });
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, InputEvent.CTRL_DOWN_MASK), "selAll");
        am.put("selAll", new AbstractAction() {
            public void actionPerformed(ActionEvent e) {
                if (!(getFocusOwner() instanceof JTextField)) selectAllImages();
            }
        });
    }

    // ── Top Bar: Nav + Path + Search + Filters ───────────────────────
    private JPanel buildTopBar() {
        JPanel wrap = new JPanel();
        wrap.setLayout(new BoxLayout(wrap, BoxLayout.Y_AXIS));
        wrap.setBackground(StudioTheme.BG_SHELL);
        wrap.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 14, 10, 14)));

        // Row 1: Nav buttons + path field + search field
        JPanel r1 = new JPanel(new BorderLayout(8, 0));
        r1.setOpaque(false);

        JPanel nav = new JPanel(new FlowLayout(FlowLayout.LEFT, 3, 0));
        nav.setOpaque(false);
        btnBack = miniIcon(IconKind.CHEVRON_LEFT, "Back");
        btnBack.setEnabled(false);
        btnBack.addActionListener(e -> {
            if (!history.isEmpty()) loadDirectory(history.pop(), false);
        });
        btnUp = miniIcon(IconKind.UPLOAD, "Up one folder");
        btnUp.addActionListener(e -> {
            File p = currentDir.getParentFile();
            if (p != null && p.isDirectory()) loadDirectory(p, true);
        });
        StudioButton btnRef = miniIcon(IconKind.ROTATE, "Refresh");
        btnRef.addActionListener(e -> loadDirectory(currentDir, false));
        nav.add(btnBack);
        nav.add(btnUp);
        nav.add(btnRef);

        txtPath = styledTextField();
        txtPath.setToolTipText("Type a folder path and press Enter");
        txtPath.addActionListener(e -> {
            File f = new File(txtPath.getText().trim());
            if (f.isDirectory()) loadDirectory(f, true);
        });

        txtSearch = styledTextField();
        txtSearch.setPreferredSize(new Dimension(210, 30));
        txtSearch.setToolTipText("Filter files by name…");
        txtSearch.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void upd() { searchQuery = txtSearch.getText().trim().toLowerCase(Locale.US); renderEntries(); }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { upd(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { upd(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { upd(); }
        });

        JPanel searchWrap = new JPanel(new BorderLayout(4, 0));
        searchWrap.setOpaque(false);
        JLabel searchLbl = new JLabel("Search");
        searchLbl.setFont(StudioTheme.FONT_SMALL);
        searchLbl.setForeground(StudioTheme.TEXT_MUTED);
        searchWrap.add(searchLbl, BorderLayout.WEST);
        searchWrap.add(txtSearch, BorderLayout.CENTER);

        r1.add(nav, BorderLayout.WEST);
        r1.add(txtPath, BorderLayout.CENTER);
        r1.add(searchWrap, BorderLayout.EAST);

        // Row 2: Filter pills + view switch
        JPanel r2 = new JPanel(new BorderLayout());
        r2.setOpaque(false);
        r2.setBorder(new EmptyBorder(8, 0, 0, 0));

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        filters.setOpaque(false);
        String[][] defs = {{"ALL", "All Images"}, {"PNG", "PNG"}, {"JPG", "JPG"}, {"WEBP", "WEBP"}, {"OTHER", "GIF / BMP / TIFF"}};
        for (String[] d : defs) {
            StudioButton fb = new StudioButton(d[1], null, "ALL".equals(d[0]) ? ButtonVariant.ACCENT_SOFT : ButtonVariant.GHOST);
            fb.setFont(StudioTheme.FONT_SMALL_BOLD);
            fb.setMargin(new Insets(0, 10, 0, 10));
            fb.setPreferredSize(new Dimension(Math.max(54, fb.getPreferredSize().width), 25));
            fb.putClientProperty("filter", d[0]);
            fb.addActionListener(e -> {
                activeFilter = d[0];
                for (StudioButton b : filterBtns) {
                    b.setVariant(d[0].equals(b.getClientProperty("filter")) ? ButtonVariant.ACCENT_SOFT : ButtonVariant.GHOST);
                }
                renderEntries();
            });
            filterBtns.add(fb);
            filters.add(fb);
        }

        JComboBox<String> cmbSort = StudioTheme.createComboBox(
                new String[]{"Name A–Z", "Newest First", "Size ↓", "Type"}, "Name A–Z");
        cmbSort.setPreferredSize(new Dimension(112, 26));
        cmbSort.setToolTipText("Sort images and folders");
        cmbSort.addActionListener(e -> {
            sortMode = String.valueOf(cmbSort.getSelectedItem());
            renderEntries();
        });

        segView = new StudioSegmentedControl(new String[]{"Grid", "List"}, idx -> {
            gridMode = (idx == 0);
            renderEntries();
        });
        segView.setPreferredSize(new Dimension(112, 26));

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightControls.setOpaque(false);
        JLabel sortLbl = new JLabel("Sort");
        sortLbl.setFont(StudioTheme.FONT_SMALL);
        sortLbl.setForeground(StudioTheme.TEXT_MUTED);
        rightControls.add(sortLbl);
        rightControls.add(cmbSort);
        rightControls.add(segView);

        r2.add(filters, BorderLayout.WEST);
        r2.add(rightControls, BorderLayout.EAST);

        wrap.add(r1);
        wrap.add(r2);
        return wrap;
    }

    // ── Left Places Sidebar ──────────────────────────────────────────
    private JPanel buildPlacesSidebar() {
        JPanel side = new JPanel();
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(186, 0));
        side.setBackground(StudioTheme.BG_PANEL);
        side.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, StudioTheme.BORDER),
                new EmptyBorder(12, 10, 12, 10)));

        JLabel hdr = new JLabel("QUICK ACCESS");
        hdr.setFont(StudioTheme.FONT_MICRO);
        hdr.setForeground(StudioTheme.TEXT_MUTED);
        hdr.setBorder(new EmptyBorder(0, 8, 8, 0));
        hdr.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(hdr);

        File home = new File(System.getProperty("user.home"));
        addPlace(side, "Workspace", new File("."), IconKind.LAYERS);
        addPlace(side, "Home", home, IconKind.FOLDER);
        addPlace(side, "Desktop", resolveUserFolder(home, "Desktop"), IconKind.FOLDER);
        addPlace(side, "Pictures", resolveUserFolder(home, "Pictures"), IconKind.FILE_IMG);
        addPlace(side, "Downloads", resolveUserFolder(home, "Downloads"), IconKind.DOWNLOAD);
        addPlace(side, "Documents", resolveUserFolder(home, "Documents"), IconKind.FILE_PDF);
        File oneDrive = new File(home, "OneDrive");
        if (oneDrive.isDirectory()) {
            addPlace(side, "OneDrive", oneDrive, IconKind.FOLDER);
        }

        File sample = new File("Untitled design");
        if (sample.isDirectory()) {
            side.add(Box.createVerticalStrut(10));
            side.add(StudioTheme.hairline());
            side.add(Box.createVerticalStrut(10));
            JLabel sh = new JLabel("PROJECT FOLDERS");
            sh.setFont(StudioTheme.FONT_MICRO);
            sh.setForeground(StudioTheme.TEXT_MUTED);
            sh.setBorder(new EmptyBorder(0, 8, 6, 0));
            sh.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(sh);
            addPlace(side, "Untitled design", sample, IconKind.FILE_IMG);
        }

        // Windows drive roots
        File[] roots = File.listRoots();
        if (roots != null && roots.length > 0) {
            side.add(Box.createVerticalStrut(10));
            side.add(StudioTheme.hairline());
            side.add(Box.createVerticalStrut(10));
            JLabel dh = new JLabel("DRIVES");
            dh.setFont(StudioTheme.FONT_MICRO);
            dh.setForeground(StudioTheme.TEXT_MUTED);
            dh.setBorder(new EmptyBorder(0, 8, 6, 0));
            dh.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(dh);
            for (File r : roots) {
                addPlace(side, r.getPath(), r, IconKind.FOLDER);
            }
        }
        side.add(Box.createVerticalGlue());
        return side;
    }

    private static File resolveUserFolder(File home, String name) {
        File direct = new File(home, name);
        if (direct.isDirectory()) return direct;
        File oneDrive = new File(new File(home, "OneDrive"), name);
        if (oneDrive.isDirectory()) return oneDrive;
        return direct;
    }

    private void addPlace(JPanel side, String label, File target, IconKind icon) {
        if (target == null || !target.exists()) return;
        StudioButton b = new StudioButton(label, icon, ButtonVariant.GHOST);
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setFont(StudioTheme.FONT_SMALL_BOLD);
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        b.setPreferredSize(new Dimension(164, 30));
        b.setMargin(new Insets(0, 8, 0, 8));
        b.setToolTipText(target.getAbsolutePath());
        b.addActionListener(e -> loadDirectory(target, true));
        placeButtons.put(b, target);
        side.add(b);
        side.add(Box.createVerticalStrut(2));
    }

    private void updateActivePlaceHighlight() {
        if (currentDir == null) return;
        String curPath;
        try {
            curPath = currentDir.getCanonicalPath();
        } catch (java.io.IOException ex) {
            curPath = currentDir.getAbsolutePath();
        }
        for (Map.Entry<StudioButton, File> en : placeButtons.entrySet()) {
            String targetPath;
            try {
                targetPath = en.getValue().getCanonicalPath();
            } catch (java.io.IOException ex) {
                targetPath = en.getValue().getAbsolutePath();
            }
            boolean match = curPath.equalsIgnoreCase(targetPath);
            en.getKey().setVariant(match ? ButtonVariant.ACCENT_SOFT : ButtonVariant.GHOST);
        }
    }

    // ── Center Grid / List Browser ───────────────────────────────────
    private JPanel buildCenterArea() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(StudioTheme.BG_CANVAS);

        gridPanel = new JPanel();
        gridPanel.setOpaque(false);
        gridPanel.setBorder(new EmptyBorder(12, 12, 12, 12));

        scrollPane = new JScrollPane(gridPanel);
        StudioTheme.styleScrollPane(scrollPane);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        lblEmpty = new JLabel("No matching images or folders in this directory", SwingConstants.CENTER);
        lblEmpty.setFont(StudioTheme.FONT_BODY);
        lblEmpty.setForeground(StudioTheme.TEXT_MUTED);
        lblEmpty.setVisible(false);

        wrap.add(scrollPane, BorderLayout.CENTER);
        return wrap;
    }

    // ── Right Preview Pane ───────────────────────────────────────────
    private JPanel buildPreviewPane() {
        previewPane = new JPanel(new BorderLayout(0, 10));
        previewPane.setPreferredSize(new Dimension(246, 0));
        previewPane.setBackground(StudioTheme.BG_PANEL);
        previewPane.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 1, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(14, 14, 14, 14)));

        JLabel hdr = new JLabel("PREVIEW");
        hdr.setFont(StudioTheme.FONT_MICRO);
        hdr.setForeground(StudioTheme.TEXT_MUTED);

        JPanel artBox = new JPanel() {
            { setOpaque(false); }
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                int w = getWidth(), h = getHeight();
                RoundRectangle2D clip = new RoundRectangle2D.Float(0, 0, w, h, 9, 9);
                g2.setColor(StudioTheme.BG_INPUT);
                g2.fill(clip);
                g2.setClip(clip);
                int cs = 9;
                for (int y = 0; y < h; y += cs) {
                    for (int x = 0; x < w; x += cs) {
                        g2.setColor(((x / cs + y / cs) % 2 == 0)
                                ? new Color(54, 54, 54) : new Color(38, 38, 38));
                        g2.fillRect(x, y, cs, cs);
                    }
                }
                if (previewImg != null) {
                    double s = Math.min((double) (w - 20) / previewImg.getWidth(), (double) (h - 20) / previewImg.getHeight());
                    int dw = Math.max(1, (int) Math.round(previewImg.getWidth() * s));
                    int dh = Math.max(1, (int) Math.round(previewImg.getHeight() * s));
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g2.drawImage(previewImg, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
                } else {
                    g2.setColor(StudioTheme.TEXT_MUTED);
                    g2.setFont(StudioTheme.FONT_SMALL);
                    String msg = "Select an image";
                    int tw = g2.getFontMetrics().stringWidth(msg);
                    g2.drawString(msg, (w - tw) / 2, h / 2 + 4);
                }
                g2.setClip(null);
                g2.setColor(StudioTheme.BORDER);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 9, 9));
                g2.dispose();
            }
        };
        artBox.setPreferredSize(new Dimension(218, 220));

        JPanel info = new JPanel();
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.setOpaque(false);
        lblPrevName = new JLabel("—");
        lblPrevName.setFont(StudioTheme.FONT_BODY_BOLD);
        lblPrevName.setForeground(StudioTheme.TEXT_PRIMARY);
        lblPrevName.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblPrevMeta = new JLabel(" ");
        lblPrevMeta.setFont(StudioTheme.FONT_SMALL);
        lblPrevMeta.setForeground(StudioTheme.TEXT_SECONDARY);
        lblPrevMeta.setAlignmentX(Component.LEFT_ALIGNMENT);

        lblPrevBadge = new StudioBadge("VERIFIED", StudioTheme.SUCCESS_SOFT, StudioTheme.SUCCESS, new Color(16, 185, 129, 100));
        lblPrevBadge.setAlignmentX(Component.LEFT_ALIGNMENT);
        lblPrevBadge.setVisible(false);

        JPanel detailsCard = new JPanel(new GridLayout(6, 2, 6, 5));
        detailsCard.setOpaque(true);
        detailsCard.setBackground(StudioTheme.BG_CARD);
        detailsCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER, 1, true),
                new EmptyBorder(10, 10, 10, 10)));
        detailsCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        detailsCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 152));

        valFormat = addDetailRow(detailsCard, "Format");
        valDims = addDetailRow(detailsCard, "Dimensions");
        valPrintMm = addDetailRow(detailsCard, "Print @300");
        valAlpha = addDetailRow(detailsCard, "Alpha");
        valSize = addDetailRow(detailsCard, "File Size");
        valModified = addDetailRow(detailsCard, "Modified");

        info.add(lblPrevName);
        info.add(Box.createVerticalStrut(3));
        info.add(lblPrevMeta);
        info.add(Box.createVerticalStrut(8));
        info.add(lblPrevBadge);
        info.add(Box.createVerticalStrut(10));
        info.add(detailsCard);

        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(hdr, BorderLayout.NORTH);
        top.add(artBox, BorderLayout.CENTER);

        previewPane.add(top, BorderLayout.NORTH);
        previewPane.add(info, BorderLayout.CENTER);
        return previewPane;
    }

    // ── Bottom Footer ────────────────────────────────────────────────
    private JPanel buildFooter() {
        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(StudioTheme.BG_SHELL);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, StudioTheme.BORDER),
                new EmptyBorder(10, 16, 10, 16)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        lblFolderStats = new JLabel("0 items");
        lblFolderStats.setFont(StudioTheme.FONT_SMALL);
        lblFolderStats.setForeground(StudioTheme.TEXT_MUTED);
        lblCount = new JLabel("0 selected");
        lblCount.setFont(StudioTheme.FONT_SMALL_BOLD);
        lblCount.setForeground(StudioTheme.TEXT_SECONDARY);
        left.add(lblFolderStats);
        left.add(new JLabel("·") {{ setForeground(StudioTheme.BORDER_STRONG); }});
        left.add(lblCount);
        btnSelectAll = new StudioButton("Select All", null, ButtonVariant.GHOST);
        btnSelectAll.setFont(StudioTheme.FONT_SMALL_BOLD);
        btnSelectAll.setPreferredSize(new Dimension(86, 26));
        btnSelectAll.addActionListener(e -> selectAllImages());
        left.add(lblCount);
        left.add(btnSelectAll);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        StudioButton btnCancel = new StudioButton("Cancel", null, ButtonVariant.SECONDARY);
        btnCancel.addActionListener(e -> dispose());
        btnOpen = new StudioButton("Add Selected", IconKind.PLUS, ButtonVariant.PRIMARY);
        btnOpen.setEnabled(false);
        btnOpen.addActionListener(e -> confirmSelection());
        right.add(btnCancel);
        right.add(btnOpen);

        foot.add(left, BorderLayout.WEST);
        foot.add(right, BorderLayout.EAST);
        return foot;
    }

    // ── Directory Loading & Filtering ────────────────────────────────
    private void loadDirectory(File dir, boolean pushHistory) {
        if (dir == null || !dir.isDirectory()) return;
        if (pushHistory && currentDir != null && !currentDir.equals(dir)) {
            history.push(currentDir);
            btnBack.setEnabled(true);
        }
        currentDir = dir;
        lastDir = dir;
        txtPath.setText(dir.getAbsolutePath());
        updateActivePlaceHighlight();
        selectedFiles.clear();
        previewFile = null;
        previewImg = null;
        updatePreview(null);
        updateSelectionUI();
        renderEntries();
    }

    private boolean matchesFilter(File f) {
        if (f.isDirectory()) {
            String lower = f.getName().toLowerCase(Locale.US);
            return !f.isHidden() && !f.getName().startsWith(".") && !IGNORED_SYS_DIRS.contains(lower);
        }
        String ext = extOf(f.getName());
        if (!IMG_EXTS.contains(ext)) return false;
        return switch (activeFilter) {
            case "PNG" -> ext.equals("png");
            case "JPG" -> ext.equals("jpg") || ext.equals("jpeg");
            case "WEBP" -> ext.equals("webp");
            case "OTHER" -> ext.equals("gif") || ext.equals("bmp") || ext.equals("tif") || ext.equals("tiff");
            default -> true;
        };
    }

    private void renderEntries() {
        int gen = loadGen.incrementAndGet();
        gridPanel.removeAll();
        displayedEntries.clear();

        File[] raw = currentDir.listFiles();
        currentFolderCount = 0;
        currentImageCount = 0;
        if (raw != null) {
            List<File> dirs = new ArrayList<>();
            List<File> imgs = new ArrayList<>();
            for (File f : raw) {
                if (!matchesFilter(f)) continue;
                if (!searchQuery.isEmpty() && !f.getName().toLowerCase(Locale.US).contains(searchQuery)) continue;
                if (f.isDirectory()) dirs.add(f);
                else imgs.add(f);
            }
            Comparator<File> byName = Comparator.comparing(f -> f.getName().toLowerCase(Locale.US));
            Comparator<File> imgCmp = switch (sortMode) {
                case "Newest First" -> Comparator.comparingLong(File::lastModified).reversed().thenComparing(byName);
                case "Size ↓" -> Comparator.comparingLong(File::length).reversed().thenComparing(byName);
                case "Type" -> Comparator.comparing((File f) -> extOf(f.getName())).thenComparing(byName);
                default -> byName;
            };
            dirs.sort(byName);
            imgs.sort(imgCmp);
            currentFolderCount = dirs.size();
            currentImageCount = imgs.size();
            displayedEntries.addAll(dirs);
            displayedEntries.addAll(imgs);
        }
        if (lblFolderStats != null) {
            lblFolderStats.setText(currentFolderCount + (currentFolderCount == 1 ? " folder" : " folders")
                    + " · " + currentImageCount + (currentImageCount == 1 ? " image" : " images"));
        }

        if (displayedEntries.isEmpty()) {
            gridPanel.setLayout(new BorderLayout());
            lblEmpty.setVisible(true);
            gridPanel.add(lblEmpty, BorderLayout.CENTER);
        } else if (gridMode) {
            gridPanel.setLayout(new WrapLayout(FlowLayout.LEFT, 10, 10));
            for (int i = 0; i < displayedEntries.size(); i++) {
                gridPanel.add(buildGridCard(displayedEntries.get(i), i, gen));
            }
        } else {
            gridPanel.setLayout(new BoxLayout(gridPanel, BoxLayout.Y_AXIS));
            for (int i = 0; i < displayedEntries.size(); i++) {
                gridPanel.add(buildListRow(displayedEntries.get(i), i, gen));
                gridPanel.add(Box.createVerticalStrut(4));
            }
        }
        gridPanel.revalidate();
        gridPanel.repaint();
        scrollPane.getVerticalScrollBar().setValue(0);
    }

    private JPanel buildGridCard(File f, int idx, int gen) {
        boolean isDir = f.isDirectory();
        boolean sel = selectedFiles.contains(f);
        StudioCard card = new StudioCard(9);
        card.setPreferredSize(new Dimension(136, 152));
        card.setLayout(new BorderLayout(0, 5));
        card.setBorder(new EmptyBorder(8, 8, 8, 8));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.setCardColors(sel ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                sel ? StudioTheme.ACCENT : StudioTheme.BORDER);

        JPanel thumb = new JPanel() {
            { setPreferredSize(new Dimension(120, 96)); setOpaque(false); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                int w = getWidth(), h = getHeight();
                if (isDir) {
                    g2.setColor(new Color(99, 102, 241, 26));
                    g2.fill(new RoundRectangle2D.Float(0, 0, w, h, 7, 7));
                    new VectorIcon(IconKind.FOLDER, 40, StudioTheme.ACCENT_HOVER).paintIcon(this, g2, (w - 40) / 2, (h - 40) / 2);
                } else {
                    RoundRectangle2D clip = new RoundRectangle2D.Float(0, 0, w, h, 7, 7);
                    g2.setClip(clip);
                    int cs = 7;
                    for (int y = 0; y < h; y += cs) {
                        for (int x = 0; x < w; x += cs) {
                            g2.setColor(((x / cs + y / cs) % 2 == 0) ? new Color(34, 42, 58) : new Color(24, 30, 44));
                            g2.fillRect(x, y, cs, cs);
                        }
                    }
                    BufferedImage ti = thumbCache.get(f.getAbsolutePath());
                    if (ti != null) {
                        double s = Math.min((double) (w - 8) / ti.getWidth(), (double) (h - 8) / ti.getHeight());
                        int dw = Math.max(1, (int) Math.round(ti.getWidth() * s));
                        int dh = Math.max(1, (int) Math.round(ti.getHeight() * s));
                        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g2.drawImage(ti, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
                    } else {
                        new VectorIcon(IconKind.FILE_IMG, 24, StudioTheme.TEXT_MUTED).paintIcon(this, g2, (w - 24) / 2, (h - 24) / 2);
                    }
                    g2.setClip(null);
                }
                g2.dispose();
            }
        };

        JPanel meta = new JPanel(new GridLayout(2, 1, 0, 1));
        meta.setOpaque(false);
        JLabel nm = new JLabel(f.getName(), SwingConstants.CENTER);
        nm.setFont(StudioTheme.FONT_SMALL_BOLD);
        nm.setForeground(StudioTheme.TEXT_PRIMARY);
        nm.setToolTipText(f.getName());
        JLabel sub = new JLabel(isDir ? folderSummary(f) : formatSize(f.length()), SwingConstants.CENTER);
        sub.setFont(StudioTheme.FONT_MICRO);
        sub.setForeground(StudioTheme.TEXT_MUTED);
        meta.add(nm);
        meta.add(sub);

        card.add(thumb, BorderLayout.CENTER);
        card.add(meta, BorderLayout.SOUTH);

        if (!isDir && !thumbCache.containsKey(f.getAbsolutePath())) {
            queueThumb(f, thumb, gen);
        }

        attachItemListeners(card, f, idx);
        return card;
    }

    private JPanel buildListRow(File f, int idx, int gen) {
        boolean isDir = f.isDirectory();
        boolean sel = selectedFiles.contains(f);
        StudioCard row = new StudioCard(7);
        row.setLayout(new BorderLayout(10, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        row.setPreferredSize(new Dimension(0, 44));
        row.setBorder(new EmptyBorder(5, 10, 5, 12));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        row.setCardColors(sel ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                sel ? StudioTheme.ACCENT : StudioTheme.BORDER);

        JPanel iconBox = new JPanel() {
            { setPreferredSize(new Dimension(32, 32)); setOpaque(false); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                StudioTheme.enableAA(g2);
                if (isDir) {
                    new VectorIcon(IconKind.FOLDER, 20, StudioTheme.ACCENT_HOVER).paintIcon(this, g2, 6, 6);
                } else {
                    BufferedImage ti = thumbCache.get(f.getAbsolutePath());
                    if (ti != null) {
                        g2.setClip(new RoundRectangle2D.Float(0, 0, 32, 32, 5, 5));
                        double s = Math.min(32.0 / ti.getWidth(), 32.0 / ti.getHeight());
                        int dw = Math.max(1, (int) Math.round(ti.getWidth() * s));
                        int dh = Math.max(1, (int) Math.round(ti.getHeight() * s));
                        g2.drawImage(ti, (32 - dw) / 2, (32 - dh) / 2, dw, dh, null);
                    } else {
                        new VectorIcon(IconKind.FILE_IMG, 18, StudioTheme.TEXT_MUTED).paintIcon(this, g2, 7, 7);
                    }
                }
                g2.dispose();
            }
        };

        JLabel nm = new JLabel(f.getName());
        nm.setFont(StudioTheme.FONT_BODY_BOLD);
        nm.setForeground(StudioTheme.TEXT_PRIMARY);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 6));
        right.setOpaque(false);
        JLabel sz = new JLabel(isDir ? folderSummary(f) : formatSize(f.length()));
        sz.setFont(StudioTheme.FONT_SMALL);
        sz.setForeground(StudioTheme.TEXT_SECONDARY);
        JLabel dt = new JLabel(new SimpleDateFormat("MMM dd, yyyy").format(new Date(f.lastModified())));
        dt.setFont(StudioTheme.FONT_SMALL);
        dt.setForeground(StudioTheme.TEXT_MUTED);
        right.add(sz);
        right.add(dt);

        row.add(iconBox, BorderLayout.WEST);
        row.add(nm, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);

        if (!isDir && !thumbCache.containsKey(f.getAbsolutePath())) {
            queueThumb(f, iconBox, gen);
        }
        attachItemListeners(row, f, idx);
        return row;
    }

    private void attachItemListeners(StudioCard card, File f, int idx) {
        card.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (!selectedFiles.contains(f)) card.setCardColors(StudioTheme.BG_CARD_HOVER, StudioTheme.BORDER_STRONG);
            }
            @Override public void mouseExited(MouseEvent e) {
                if (!selectedFiles.contains(f)) card.setCardColors(StudioTheme.BG_CARD, StudioTheme.BORDER);
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    if (f.isDirectory()) loadDirectory(f, true);
                    else {
                        selectedFiles.clear();
                        selectedFiles.add(f);
                        confirmSelection();
                    }
                    return;
                }
                if (f.isDirectory()) {
                    loadDirectory(f, true);
                    return;
                }
                if (e.isShiftDown() && lastClickIdx >= 0) {
                    int a = Math.min(lastClickIdx, idx), b = Math.max(lastClickIdx, idx);
                    for (int i = a; i <= b; i++) {
                        File ef = displayedEntries.get(i);
                        if (!ef.isDirectory()) selectedFiles.add(ef);
                    }
                } else if (e.isControlDown() || e.isMetaDown()) {
                    if (selectedFiles.contains(f)) selectedFiles.remove(f);
                    else selectedFiles.add(f);
                } else {
                    selectedFiles.clear();
                    selectedFiles.add(f);
                }
                lastClickIdx = idx;
                updateSelectionUI();
                updatePreview(f);
                refreshCardHighlights();
            }
        });
    }

    private void refreshCardHighlights() {
        Component[] comps = gridPanel.getComponents();
        int idx = 0;
        for (Component c : comps) {
            if (c instanceof StudioCard sc && idx < displayedEntries.size()) {
                boolean sel = selectedFiles.contains(displayedEntries.get(idx));
                sc.setCardColors(sel ? StudioTheme.ACCENT_SOFT : StudioTheme.BG_CARD,
                        sel ? StudioTheme.ACCENT : StudioTheme.BORDER);
                idx++;
            }
        }
    }

    private void selectAllImages() {
        selectedFiles.clear();
        for (File f : displayedEntries) {
            if (!f.isDirectory()) selectedFiles.add(f);
        }
        updateSelectionUI();
        if (!selectedFiles.isEmpty()) updatePreview(selectedFiles.iterator().next());
        refreshCardHighlights();
    }

    private void updateSelectionUI() {
        int n = selectedFiles.size();
        lblCount.setText(n == 1 ? "1 image selected" : n + " images selected");
        btnOpen.setEnabled(n > 0);
        btnOpen.setText(n > 0 ? "Add Selected (" + n + ")" : "Add Selected");
    }

    private void confirmSelection() {
        if (selectedFiles.isEmpty()) return;
        result = selectedFiles.toArray(new File[0]);
        dispose();
    }

    private void updatePreview(File f) {
        previewFile = f;
        if (f == null || f.isDirectory()) {
            previewImg = null;
            lblPrevName.setText("—");
            lblPrevName.setToolTipText(null);
            lblPrevMeta.setText(" ");
            lblPrevBadge.setVisible(false);
            if (valFormat != null) {
                valFormat.setText("—");
                valDims.setText("—");
                valPrintMm.setText("—");
                valAlpha.setText("—");
                valSize.setText("—");
                valModified.setText("—");
            }
            previewPane.repaint();
            return;
        }
        lblPrevName.setText(f.getName());
        lblPrevName.setToolTipText(f.getAbsolutePath());
        lblPrevMeta.setText(metaCache.getOrDefault(f.getAbsolutePath(), formatSize(f.length())));
        previewImg = thumbCache.get(f.getAbsolutePath());
        String[] d = detailCache.get(f.getAbsolutePath());
        if (valFormat != null) {
            valFormat.setText(extOf(f.getName()).toUpperCase(Locale.US));
            valDims.setText(d != null ? d[0] : "Loading…");
            valPrintMm.setText(d != null ? d[1] : "—");
            valAlpha.setText(d != null ? d[2] : "—");
            valSize.setText(formatSize(f.length()));
            valModified.setText(new SimpleDateFormat("MMM dd, yyyy HH:mm").format(new Date(f.lastModified())));
        }
        lblPrevBadge.setVisible(true);
        try {
            SecurityGuard.validateImageFile(f);
            lblPrevBadge.setText("VERIFIED IMAGE");
            ((StudioBadge) lblPrevBadge).updateColors(StudioTheme.SUCCESS_SOFT, StudioTheme.SUCCESS, new Color(16, 185, 129, 100));
        } catch (Exception ex) {
            lblPrevBadge.setText("UNVERIFIED");
            ((StudioBadge) lblPrevBadge).updateColors(StudioTheme.DANGER_SOFT, StudioTheme.DANGER, new Color(239, 68, 68, 120));
        }
        previewPane.repaint();
    }

    private void queueThumb(File f, Component target, int gen) {
        thumbPool.submit(() -> {
            if (gen != loadGen.get()) return;
            try {
                try (ImageInputStream iis = ImageIO.createImageInputStream(f)) {
                    if (iis == null) return;
                    Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
                    if (!readers.hasNext()) return;
                    ImageReader r = readers.next();
                    try {
                        r.setInput(iis, true, true);
                        int w = r.getWidth(0), h = r.getHeight(0);
                        String meta = w + " × " + h + " px  ·  " + formatSize(f.length());
                        metaCache.put(f.getAbsolutePath(), meta);
                        String printMm = String.format(Locale.US, "%.0f × %.0f mm", w * 25.4 / 300.0, h * 25.4 / 300.0);
                        String alphaTxt = "—";
                        if (w > 0 && h > 0 && (long) w * h <= SecurityGuard.MAX_IMAGE_PIXELS) {
                            BufferedImage raw = r.read(0);
                            if (raw != null) {
                                boolean hasAlpha = raw.getColorModel().hasAlpha();
                                alphaTxt = hasAlpha ? "Transparent (RGBA)" : "Opaque (RGB)";
                                double s = Math.min(220.0 / w, 220.0 / h);
                                int tw = Math.max(1, (int) Math.round(w * Math.min(1.0, s)));
                                int th = Math.max(1, (int) Math.round(h * Math.min(1.0, s)));
                                BufferedImage tb = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
                                Graphics2D g = tb.createGraphics();
                                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                                g.drawImage(raw, 0, 0, tw, th, null);
                                g.dispose();
                                thumbCache.put(f.getAbsolutePath(), tb);
                            }
                        }
                        detailCache.put(f.getAbsolutePath(), new String[]{w + " × " + h + " px", printMm, alphaTxt});
                    } finally {
                        r.dispose();
                    }
                }
                SwingUtilities.invokeLater(() -> {
                    target.repaint();
                    if (f.equals(previewFile)) {
                        previewImg = thumbCache.get(f.getAbsolutePath());
                        lblPrevMeta.setText(metaCache.getOrDefault(f.getAbsolutePath(), formatSize(f.length())));
                        String[] d = detailCache.get(f.getAbsolutePath());
                        if (d != null && valDims != null) {
                            valDims.setText(d[0]);
                            valPrintMm.setText(d[1]);
                            valAlpha.setText(d[2]);
                        }
                        previewPane.repaint();
                    }
                });
            } catch (Exception ignored) {}
        });
    }

    // ── Helpers ──────────────────────────────────────────────────────
    private JLabel addDetailRow(JPanel card, String label) {
        JLabel k = new JLabel(label);
        k.setFont(StudioTheme.FONT_MICRO);
        k.setForeground(StudioTheme.TEXT_MUTED);
        JLabel v = new JLabel("—");
        v.setFont(StudioTheme.FONT_SMALL_BOLD);
        v.setForeground(StudioTheme.TEXT_PRIMARY);
        v.setHorizontalAlignment(SwingConstants.RIGHT);
        card.add(k);
        card.add(v);
        return v;
    }

    private String folderSummary(File dir) {
        String key = dir.getAbsolutePath();
        String cached = folderCountCache.get(key);
        if (cached != null) return cached;
        File[] children = dir.listFiles();
        if (children == null) {
            folderCountCache.put(key, "Folder");
            return "Folder";
        }
        int imgs = 0, total = 0;
        for (File c : children) {
            if (c.isHidden() || c.getName().startsWith(".")) continue;
            total++;
            if (!c.isDirectory() && IMG_EXTS.contains(extOf(c.getName()))) imgs++;
        }
        String label = imgs > 0 ? (imgs + (imgs == 1 ? " image" : " images")) : (total + (total == 1 ? " item" : " items"));
        folderCountCache.put(key, label);
        return label;
    }

    private StudioButton miniIcon(IconKind ic, String tip) {
        StudioButton b = new StudioButton("", ic, ButtonVariant.SECONDARY);
        b.setPreferredSize(new Dimension(30, 30));
        b.setMargin(new Insets(0, 0, 0, 0));
        b.setToolTipText(tip);
        return b;
    }

    private JTextField styledTextField() {
        JTextField tf = new JTextField();
        tf.setBackground(StudioTheme.BG_INPUT);
        tf.setForeground(StudioTheme.TEXT_PRIMARY);
        tf.setCaretColor(StudioTheme.CYAN);
        tf.setFont(StudioTheme.FONT_SMALL);
        tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(StudioTheme.BORDER, 1, true),
                new EmptyBorder(5, 10, 5, 10)));
        tf.setPreferredSize(new Dimension(0, 30));
        return tf;
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.US);
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    /**
     * Simple wrapping FlowLayout that reports proper preferred height inside JScrollPane.
     */
    @SuppressWarnings("serial")
    private static class WrapLayout extends FlowLayout {
        WrapLayout(int align, int hgap, int vgap) { super(align, hgap, vgap); }
        @Override public Dimension preferredLayoutSize(Container target) {
            synchronized (target.getTreeLock()) {
                int targetW = target.getWidth();
                if (targetW <= 0) targetW = 600;
                Insets ins = target.getInsets();
                int maxW = targetW - ins.left - ins.right - getHgap() * 2;
                int x = 0, y = ins.top + getVgap(), rowH = 0;
                for (Component c : target.getComponents()) {
                    if (!c.isVisible()) continue;
                    Dimension d = c.getPreferredSize();
                    if (x == 0 || x + d.width <= maxW) {
                        if (x > 0) x += getHgap();
                        x += d.width;
                        rowH = Math.max(rowH, d.height);
                    } else {
                        x = d.width;
                        y += getVgap() + rowH;
                        rowH = d.height;
                    }
                }
                y += rowH + getVgap() + ins.bottom;
                return new Dimension(targetW, y);
            }
        }
    }
}
