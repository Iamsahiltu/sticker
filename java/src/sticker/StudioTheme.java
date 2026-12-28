package sticker;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.text.DecimalFormat;

/**
 * Production dark-studio design system for Sticker Studio Pro.
 * Pure Java2D / Swing, zero external dependencies.
 */
public final class StudioTheme {
    private StudioTheme() {}

    // ── Neutral Pro Graphite Design Tokens (Adobe / Affinity style) ──
    public static final Color BG_CANVAS      = new Color(28, 28, 28);     // #1C1C1C
    public static final Color BG_SHELL       = new Color(43, 43, 43);     // #2B2B2B
    public static final Color BG_PANEL       = new Color(37, 37, 37);     // #252525
    public static final Color BG_CARD        = new Color(49, 49, 49);     // #313131
    public static final Color BG_CARD_HOVER  = new Color(62, 62, 62);     // #3E3E3E
    public static final Color BG_INPUT       = new Color(26, 26, 26);     // #1A1A1A
    public static final Color BORDER         = new Color(58, 58, 58);     // #3A3A3A
    public static final Color BORDER_STRONG  = new Color(82, 82, 82);     // #525252

    public static final Color ACCENT         = new Color(38, 128, 235);   // #2680EB (Adobe Spectrum Blue)
    public static final Color ACCENT_HOVER   = new Color(55, 142, 240);   // #378EF0
    public static final Color ACCENT_PRESS   = new Color(20, 115, 230);   // #1473E6
    public static final Color ACCENT_SOFT    = new Color(34, 58, 90);     // #223A5A

    public static final Color CYAN           = new Color(75, 156, 245);   // restrained pro selection blue
    public static final Color SUCCESS        = new Color(45, 157, 120);   // #2D9D78 (muted emerald)
    public static final Color SUCCESS_SOFT   = new Color(26, 56, 46);
    public static final Color WARNING        = new Color(218, 123, 17);   // #DA7B11 (muted amber)
    public static final Color WARNING_SOFT   = new Color(61, 43, 21);
    public static final Color DANGER         = new Color(215, 55, 63);    // #D7373F
    public static final Color DANGER_SOFT    = new Color(64, 28, 30);

    public static final Color TEXT_PRIMARY   = new Color(235, 235, 235);  // #EBEBEB
    public static final Color TEXT_SECONDARY = new Color(180, 180, 180);  // #B4B4B4
    public static final Color TEXT_MUTED     = new Color(138, 138, 138);  // #8A8A8A

    public static final Color DOT_GRID       = new Color(38, 38, 38);     // #262626

    // ── Typography ───────────────────────────────────────────────────
    private static final String FONT_FAMILY = pickFontFamily();

    private static String pickFontFamily() {
        String[] prefs = {"Segoe UI", "Inter", "SF Pro Text", "SansSerif"};
        String[] avail = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String p : prefs) {
            for (String a : avail) {
                if (a.equalsIgnoreCase(p)) return p;
            }
        }
        return Font.SANS_SERIF;
    }

    public static Font font(int style, float size) {
        return new Font(FONT_FAMILY, style, Math.round(size));
    }

    public static final Font FONT_TITLE      = font(Font.BOLD, 15f);
    public static final Font FONT_HEADING    = font(Font.BOLD, 12f);
    public static final Font FONT_BODY       = font(Font.PLAIN, 12f);
    public static final Font FONT_BODY_BOLD  = font(Font.BOLD, 12f);
    public static final Font FONT_SMALL      = font(Font.PLAIN, 11f);
    public static final Font FONT_SMALL_BOLD = font(Font.BOLD, 10.5f);
    public static final Font FONT_MICRO      = font(Font.BOLD, 9.5f);

    public static void enableAA(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    public static void applyGlobalDefaults() {
        UIManager.put("ToolTip.background", BG_CARD);
        UIManager.put("ToolTip.foreground", TEXT_PRIMARY);
        UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_STRONG, 1),
                new EmptyBorder(4, 8, 4, 8)));
        UIManager.put("ToolTip.font", FONT_SMALL);
        UIManager.put("OptionPane.background", BG_PANEL);
        UIManager.put("Panel.background", BG_PANEL);
        UIManager.put("OptionPane.messageForeground", TEXT_PRIMARY);
        UIManager.put("OptionPane.messageFont", FONT_BODY);
    }

    // ── Vector Icons (zero font/emoji dependency) ────────────────────
    public enum IconKind {
        PLUS, MINUS, CLOSE, TRASH, ROTATE, FLIP_H, FLIP_V,
        ALIGN, FILL, FOLDER, KEY, INFO, MAGIC, SPARKLE,
        CHEVRON_LEFT, CHEVRON_RIGHT, CHEVRON_DOWN,
        ZOOM_IN, ZOOM_OUT, FIT, UPLOAD, SCISSORS,
        LAYERS, SLIDERS, DOWNLOAD, FILE_PDF, FILE_SVG, FILE_DXF, FILE_IMG, FILE_ZIP,
        UNDO, REDO, COPY, SAVE
    }

    public static class VectorIcon implements Icon {
        private final IconKind kind;
        private final int size;
        private final Color color;

        public VectorIcon(IconKind kind, int size, Color color) {
            this.kind = kind;
            this.size = size;
            this.color = color;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableAA(g2);
            g2.translate(x, y);
            float s = size;
            g2.setColor(color);
            g2.setStroke(new BasicStroke(Math.max(1.3f, s / 10.5f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            switch (kind) {
                case PLUS -> {
                    g2.draw(new Line2D.Float(s * 0.5f, s * 0.2f, s * 0.5f, s * 0.8f));
                    g2.draw(new Line2D.Float(s * 0.2f, s * 0.5f, s * 0.8f, s * 0.5f));
                }
                case MINUS -> g2.draw(new Line2D.Float(s * 0.22f, s * 0.5f, s * 0.78f, s * 0.5f));
                case CLOSE -> {
                    g2.draw(new Line2D.Float(s * 0.26f, s * 0.26f, s * 0.74f, s * 0.74f));
                    g2.draw(new Line2D.Float(s * 0.74f, s * 0.26f, s * 0.26f, s * 0.74f));
                }
                case TRASH -> {
                    g2.draw(new Line2D.Float(s * 0.2f, s * 0.26f, s * 0.8f, s * 0.26f));
                    g2.draw(new Line2D.Float(s * 0.38f, s * 0.16f, s * 0.62f, s * 0.16f));
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.28f, s * 0.26f);
                    p.lineTo(s * 0.33f, s * 0.82f);
                    p.lineTo(s * 0.67f, s * 0.82f);
                    p.lineTo(s * 0.72f, s * 0.26f);
                    g2.draw(p);
                }
                case ROTATE -> {
                    g2.draw(new Arc2D.Float(s * 0.18f, s * 0.18f, s * 0.64f, s * 0.64f, 50, -280, Arc2D.OPEN));
                    Path2D a = new Path2D.Float();
                    a.moveTo(s * 0.58f, s * 0.10f);
                    a.lineTo(s * 0.74f, s * 0.25f);
                    a.lineTo(s * 0.55f, s * 0.36f);
                    g2.draw(a);
                }
                case FLIP_H -> {
                    g2.draw(new Line2D.Float(s * 0.5f, s * 0.14f, s * 0.5f, s * 0.86f));
                    Path2D l = new Path2D.Float();
                    l.moveTo(s * 0.36f, s * 0.28f); l.lineTo(s * 0.16f, s * 0.72f); l.lineTo(s * 0.36f, s * 0.72f); l.closePath();
                    g2.fill(l);
                    Path2D r = new Path2D.Float();
                    r.moveTo(s * 0.64f, s * 0.28f); r.lineTo(s * 0.84f, s * 0.72f); r.lineTo(s * 0.64f, s * 0.72f); r.closePath();
                    g2.draw(r);
                }
                case FLIP_V -> {
                    g2.draw(new Line2D.Float(s * 0.14f, s * 0.5f, s * 0.86f, s * 0.5f));
                    Path2D t = new Path2D.Float();
                    t.moveTo(s * 0.28f, s * 0.36f); t.lineTo(s * 0.72f, s * 0.16f); t.lineTo(s * 0.72f, s * 0.36f); t.closePath();
                    g2.fill(t);
                    Path2D b = new Path2D.Float();
                    b.moveTo(s * 0.28f, s * 0.64f); b.lineTo(s * 0.72f, s * 0.84f); b.lineTo(s * 0.72f, s * 0.64f); b.closePath();
                    g2.draw(b);
                }
                case ALIGN -> {
                    g2.draw(new Line2D.Float(s * 0.5f, s * 0.12f, s * 0.5f, s * 0.88f));
                    g2.draw(new RoundRectangle2D.Float(s * 0.24f, s * 0.24f, s * 0.52f, s * 0.2f, 3, 3));
                    g2.draw(new RoundRectangle2D.Float(s * 0.16f, s * 0.56f, s * 0.68f, s * 0.2f, 3, 3));
                }
                case FILL -> {
                    float gap = s * 0.1f;
                    float w = s * 0.3f;
                    g2.draw(new RoundRectangle2D.Float(s * 0.15f, s * 0.15f, w, w, 2, 2));
                    g2.fill(new RoundRectangle2D.Float(s * 0.15f + w + gap, s * 0.15f, w, w, 2, 2));
                    g2.fill(new RoundRectangle2D.Float(s * 0.15f, s * 0.15f + w + gap, w, w, 2, 2));
                    g2.draw(new RoundRectangle2D.Float(s * 0.15f + w + gap, s * 0.15f + w + gap, w, w, 2, 2));
                }
                case FOLDER -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.14f, s * 0.30f);
                    p.lineTo(s * 0.14f, s * 0.78f);
                    p.lineTo(s * 0.86f, s * 0.78f);
                    p.lineTo(s * 0.86f, s * 0.32f);
                    p.lineTo(s * 0.50f, s * 0.32f);
                    p.lineTo(s * 0.42f, s * 0.22f);
                    p.lineTo(s * 0.18f, s * 0.22f);
                    p.closePath();
                    g2.draw(p);
                }
                case KEY -> {
                    g2.draw(new Ellipse2D.Float(s * 0.14f, s * 0.30f, s * 0.36f, s * 0.36f));
                    g2.draw(new Line2D.Float(s * 0.50f, s * 0.48f, s * 0.86f, s * 0.48f));
                    g2.draw(new Line2D.Float(s * 0.72f, s * 0.48f, s * 0.72f, s * 0.66f));
                    g2.draw(new Line2D.Float(s * 0.84f, s * 0.48f, s * 0.84f, s * 0.62f));
                }
                case INFO -> {
                    g2.draw(new Ellipse2D.Float(s * 0.14f, s * 0.14f, s * 0.72f, s * 0.72f));
                    g2.draw(new Line2D.Float(s * 0.5f, s * 0.46f, s * 0.5f, s * 0.70f));
                    g2.fill(new Ellipse2D.Float(s * 0.45f, s * 0.29f, s * 0.10f, s * 0.10f));
                }
                case MAGIC -> {
                    g2.draw(new Line2D.Float(s * 0.20f, s * 0.80f, s * 0.68f, s * 0.32f));
                    g2.draw(new Line2D.Float(s * 0.68f, s * 0.12f, s * 0.68f, s * 0.26f));
                    g2.draw(new Line2D.Float(s * 0.61f, s * 0.19f, s * 0.75f, s * 0.19f));
                    g2.draw(new Line2D.Float(s * 0.82f, s * 0.34f, s * 0.82f, s * 0.46f));
                    g2.draw(new Line2D.Float(s * 0.76f, s * 0.40f, s * 0.88f, s * 0.40f));
                }
                case SPARKLE -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.50f, s * 0.12f);
                    p.quadTo(s * 0.55f, s * 0.45f, s * 0.88f, s * 0.50f);
                    p.quadTo(s * 0.55f, s * 0.55f, s * 0.50f, s * 0.88f);
                    p.quadTo(s * 0.45f, s * 0.55f, s * 0.12f, s * 0.50f);
                    p.quadTo(s * 0.45f, s * 0.45f, s * 0.50f, s * 0.12f);
                    p.closePath();
                    g2.draw(p);
                }
                case CHEVRON_LEFT -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.62f, s * 0.22f); p.lineTo(s * 0.34f, s * 0.50f); p.lineTo(s * 0.62f, s * 0.78f);
                    g2.draw(p);
                }
                case CHEVRON_RIGHT -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.38f, s * 0.22f); p.lineTo(s * 0.66f, s * 0.50f); p.lineTo(s * 0.38f, s * 0.78f);
                    g2.draw(p);
                }
                case CHEVRON_DOWN -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(s * 0.24f, s * 0.38f); p.lineTo(s * 0.50f, s * 0.64f); p.lineTo(s * 0.76f, s * 0.38f);
                    g2.draw(p);
                }
                case ZOOM_IN -> {
                    g2.draw(new Ellipse2D.Float(s * 0.16f, s * 0.16f, s * 0.52f, s * 0.52f));
                    g2.draw(new Line2D.Float(s * 0.62f, s * 0.62f, s * 0.84f, s * 0.84f));
                    g2.draw(new Line2D.Float(s * 0.42f, s * 0.29f, s * 0.42f, s * 0.55f));
                    g2.draw(new Line2D.Float(s * 0.29f, s * 0.42f, s * 0.55f, s * 0.42f));
                }
                case ZOOM_OUT -> {
                    g2.draw(new Ellipse2D.Float(s * 0.16f, s * 0.16f, s * 0.52f, s * 0.52f));
                    g2.draw(new Line2D.Float(s * 0.62f, s * 0.62f, s * 0.84f, s * 0.84f));
                    g2.draw(new Line2D.Float(s * 0.29f, s * 0.42f, s * 0.55f, s * 0.42f));
                }
                case FIT -> {
                    g2.draw(new Line2D.Float(s * 0.16f, s * 0.36f, s * 0.16f, s * 0.16f));
                    g2.draw(new Line2D.Float(s * 0.16f, s * 0.16f, s * 0.36f, s * 0.16f));
                    g2.draw(new Line2D.Float(s * 0.64f, s * 0.16f, s * 0.84f, s * 0.16f));
                    g2.draw(new Line2D.Float(s * 0.84f, s * 0.16f, s * 0.84f, s * 0.36f));
                    g2.draw(new Line2D.Float(s * 0.84f, s * 0.64f, s * 0.84f, s * 0.84f));
                    g2.draw(new Line2D.Float(s * 0.84f, s * 0.84f, s * 0.64f, s * 0.84f));
                    g2.draw(new Line2D.Float(s * 0.36f, s * 0.84f, s * 0.16f, s * 0.84f));
                    g2.draw(new Line2D.Float(s * 0.16f, s * 0.84f, s * 0.16f, s * 0.64f));
                }
                case UPLOAD -> {
                    g2.draw(new Line2D.Float(s * 0.50f, s * 0.66f, s * 0.50f, s * 0.20f));
                    Path2D a = new Path2D.Float();
                    a.moveTo(s * 0.30f, s * 0.40f); a.lineTo(s * 0.50f, s * 0.19f); a.lineTo(s * 0.70f, s * 0.40f);
                    g2.draw(a);
                    Path2D b = new Path2D.Float();
                    b.moveTo(s * 0.18f, s * 0.64f); b.lineTo(s * 0.18f, s * 0.82f); b.lineTo(s * 0.82f, s * 0.82f); b.lineTo(s * 0.82f, s * 0.64f);
                    g2.draw(b);
                }
                case DOWNLOAD -> {
                    g2.draw(new Line2D.Float(s * 0.50f, s * 0.18f, s * 0.50f, s * 0.64f));
                    Path2D a = new Path2D.Float();
                    a.moveTo(s * 0.30f, s * 0.46f); a.lineTo(s * 0.50f, s * 0.66f); a.lineTo(s * 0.70f, s * 0.46f);
                    g2.draw(a);
                    Path2D b = new Path2D.Float();
                    b.moveTo(s * 0.18f, s * 0.68f); b.lineTo(s * 0.18f, s * 0.84f); b.lineTo(s * 0.82f, s * 0.84f); b.lineTo(s * 0.82f, s * 0.68f);
                    g2.draw(b);
                }
                case SCISSORS -> {
                    g2.draw(new Ellipse2D.Float(s * 0.14f, s * 0.18f, s * 0.26f, s * 0.26f));
                    g2.draw(new Ellipse2D.Float(s * 0.14f, s * 0.56f, s * 0.26f, s * 0.26f));
                    g2.draw(new Line2D.Float(s * 0.38f, s * 0.38f, s * 0.86f, s * 0.74f));
                    g2.draw(new Line2D.Float(s * 0.38f, s * 0.62f, s * 0.86f, s * 0.26f));
                }
                case LAYERS -> {
                    Path2D p1 = new Path2D.Float();
                    p1.moveTo(s * 0.50f, s * 0.16f); p1.lineTo(s * 0.86f, s * 0.36f); p1.lineTo(s * 0.50f, s * 0.56f); p1.lineTo(s * 0.14f, s * 0.36f); p1.closePath();
                    g2.draw(p1);
                    Path2D p2 = new Path2D.Float();
                    p2.moveTo(s * 0.14f, s * 0.54f); p2.lineTo(s * 0.50f, s * 0.74f); p2.lineTo(s * 0.86f, s * 0.54f);
                    g2.draw(p2);
                    Path2D p3 = new Path2D.Float();
                    p3.moveTo(s * 0.14f, s * 0.70f); p3.lineTo(s * 0.50f, s * 0.88f); p3.lineTo(s * 0.86f, s * 0.70f);
                    g2.draw(p3);
                }
                case SLIDERS -> {
                    g2.draw(new Line2D.Float(s * 0.16f, s * 0.28f, s * 0.84f, s * 0.28f));
                    g2.fill(new Ellipse2D.Float(s * 0.32f, s * 0.19f, s * 0.18f, s * 0.18f));
                    g2.draw(new Line2D.Float(s * 0.16f, s * 0.52f, s * 0.84f, s * 0.52f));
                    g2.fill(new Ellipse2D.Float(s * 0.56f, s * 0.43f, s * 0.18f, s * 0.18f));
                    g2.draw(new Line2D.Float(s * 0.16f, s * 0.76f, s * 0.84f, s * 0.76f));
                    g2.fill(new Ellipse2D.Float(s * 0.24f, s * 0.67f, s * 0.18f, s * 0.18f));
                }
                case UNDO -> {
                    Path2D a = new Path2D.Float();
                    a.moveTo(s * 0.36f, s * 0.22f); a.lineTo(s * 0.16f, s * 0.42f); a.lineTo(s * 0.36f, s * 0.62f);
                    g2.draw(a);
                    g2.draw(new Arc2D.Float(s * 0.20f, s * 0.42f, s * 0.62f, s * 0.46f, 165, -165, Arc2D.OPEN));
                }
                case REDO -> {
                    Path2D a = new Path2D.Float();
                    a.moveTo(s * 0.64f, s * 0.22f); a.lineTo(s * 0.84f, s * 0.42f); a.lineTo(s * 0.64f, s * 0.62f);
                    g2.draw(a);
                    g2.draw(new Arc2D.Float(s * 0.18f, s * 0.42f, s * 0.62f, s * 0.46f, 15, 165, Arc2D.OPEN));
                }
                case COPY -> {
                    g2.draw(new RoundRectangle2D.Float(s * 0.32f, s * 0.30f, s * 0.50f, s * 0.54f, 3, 3));
                    Path2D back = new Path2D.Float();
                    back.moveTo(s * 0.64f, s * 0.30f);
                    back.lineTo(s * 0.64f, s * 0.16f);
                    back.lineTo(s * 0.18f, s * 0.16f);
                    back.lineTo(s * 0.18f, s * 0.66f);
                    back.lineTo(s * 0.32f, s * 0.66f);
                    g2.draw(back);
                }
                case SAVE -> {
                    Path2D body = new Path2D.Float();
                    body.moveTo(s * 0.16f, s * 0.16f);
                    body.lineTo(s * 0.72f, s * 0.16f);
                    body.lineTo(s * 0.86f, s * 0.30f);
                    body.lineTo(s * 0.86f, s * 0.86f);
                    body.lineTo(s * 0.16f, s * 0.86f);
                    body.closePath();
                    g2.draw(body);
                    g2.draw(new Rectangle2D.Float(s * 0.30f, s * 0.16f, s * 0.32f, s * 0.24f));
                    g2.draw(new Rectangle2D.Float(s * 0.28f, s * 0.56f, s * 0.44f, s * 0.30f));
                }
                case FILE_PDF, FILE_SVG, FILE_DXF, FILE_IMG, FILE_ZIP -> {
                    Path2D doc = new Path2D.Float();
                    doc.moveTo(s * 0.22f, s * 0.12f);
                    doc.lineTo(s * 0.60f, s * 0.12f);
                    doc.lineTo(s * 0.80f, s * 0.32f);
                    doc.lineTo(s * 0.80f, s * 0.88f);
                    doc.lineTo(s * 0.22f, s * 0.88f);
                    doc.closePath();
                    g2.draw(doc);
                    g2.draw(new Line2D.Float(s * 0.58f, s * 0.12f, s * 0.58f, s * 0.32f));
                    g2.draw(new Line2D.Float(s * 0.58f, s * 0.32f, s * 0.80f, s * 0.32f));
                    g2.draw(new Line2D.Float(s * 0.34f, s * 0.56f, s * 0.66f, s * 0.56f));
                    g2.draw(new Line2D.Float(s * 0.34f, s * 0.71f, s * 0.56f, s * 0.71f));
                }
            }
            g2.dispose();
        }
    }

    // ── StudioButton ─────────────────────────────────────────────────
    public enum ButtonVariant { PRIMARY, SECONDARY, GHOST, DANGER, SUCCESS, WARNING, ACCENT_SOFT }

    @SuppressWarnings("serial")
    public static class StudioButton extends JButton {
        private ButtonVariant variant;
        private boolean hovered = false;
        private boolean pressed = false;
        private int radius = 4;

        public StudioButton(String text, IconKind iconKind, ButtonVariant variant) {
            super(text);
            this.variant = variant;
            if (iconKind != null) {
                setIcon(new VectorIcon(iconKind, 14, fgFor(variant)));
                setIconTextGap(6);
            }
            setFont(FONT_BODY_BOLD);
            setFocusPainted(false);
            setBorderPainted(false);
            setContentAreaFilled(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMargin(new Insets(0, 12, 0, 12));
            setPreferredSize(new Dimension(Math.max(32, getPreferredSize().width + 14), 31));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hovered = false; pressed = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { pressed = true; repaint(); }
                @Override public void mouseReleased(MouseEvent e) { pressed = false; repaint(); }
            });
        }

        public void setVariant(ButtonVariant v) {
            this.variant = v;
            setForeground(fgFor(v));
            repaint();
        }

        public void setRadius(int r) { this.radius = r; repaint(); }

        private Color fgFor(ButtonVariant v) {
            return switch (v) {
                case PRIMARY, DANGER, SUCCESS, WARNING -> Color.WHITE;
                case ACCENT_SOFT -> ACCENT_HOVER;
                case SECONDARY -> TEXT_PRIMARY;
                case GHOST -> TEXT_SECONDARY;
            };
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableAA(g2);
            int w = getWidth(), h = getHeight();
            Color bg, border = null;
            boolean enabled = isEnabled();

            switch (variant) {
                case PRIMARY -> bg = !enabled ? BG_CARD : (pressed ? ACCENT_PRESS : (hovered ? ACCENT_HOVER : ACCENT));
                case SECONDARY -> {
                    bg = !enabled ? BG_PANEL : (pressed ? BG_INPUT : (hovered ? BG_CARD_HOVER : BG_CARD));
                    border = hovered && enabled ? BORDER_STRONG : BORDER;
                }
                case GHOST -> {
                    bg = hovered && enabled ? BG_CARD : new Color(0, 0, 0, 0);
                    border = null;
                }
                case DANGER -> bg = !enabled ? BG_CARD : (pressed ? new Color(185, 28, 28) : (hovered ? new Color(248, 113, 113) : DANGER));
                case SUCCESS -> bg = !enabled ? BG_CARD : (pressed ? new Color(4, 120, 87) : (hovered ? new Color(52, 211, 153) : SUCCESS));
                case WARNING -> {
                    bg = !enabled ? BG_CARD : (pressed ? new Color(82, 54, 14) : (hovered ? new Color(92, 62, 16) : WARNING_SOFT));
                    border = new Color(180, 115, 18);
                }
                case ACCENT_SOFT -> {
                    bg = !enabled ? BG_PANEL : (hovered ? new Color(50, 53, 112) : ACCENT_SOFT);
                    border = new Color(79, 82, 175);
                }
                default -> bg = BG_CARD;
            }

            if (bg.getAlpha() > 0) {
                g2.setColor(bg);
                g2.fill(new RoundRectangle2D.Float(0, 0, w, h, radius, radius));
            }
            if (border != null) {
                g2.setColor(border);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, radius, radius));
            }
            if (isFocusOwner() && enabled) {
                g2.setColor(CYAN);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(new RoundRectangle2D.Float(1f, 1f, w - 2f, h - 2f, radius, radius));
            }

            Color fg = !enabled ? TEXT_MUTED : (variant == ButtonVariant.WARNING ? new Color(252, 211, 77) : fgFor(variant));
            if (variant == ButtonVariant.GHOST && hovered && enabled) fg = TEXT_PRIMARY;
            setForeground(fg);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ── StudioBadge ──────────────────────────────────────────────────
    @SuppressWarnings("serial")
    public static class StudioBadge extends JLabel {
        private Color bg;
        private Color borderColor;

        public StudioBadge(String text, Color bg, Color fg, Color borderColor) {
            super(text, SwingConstants.CENTER);
            this.bg = bg;
            this.borderColor = borderColor;
            setForeground(fg);
            setFont(FONT_MICRO);
            setBorder(new EmptyBorder(2, 6, 2, 6));
            setOpaque(false);
        }

        public void updateColors(Color bg, Color fg, Color borderColor) {
            this.bg = bg;
            this.borderColor = borderColor;
            setForeground(fg);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableAA(g2);
            g2.setColor(bg);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 4, 4));
            if (borderColor != null) {
                g2.setColor(borderColor);
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 4, 4));
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ── StudioCard ───────────────────────────────────────────────────
    @SuppressWarnings("serial")
    public static class StudioCard extends JPanel {
        private final int radius;
        private Color fill = BG_CARD;
        private Color stroke = BORDER;

        public StudioCard(int radius) {
            this.radius = radius;
            setOpaque(false);
        }

        public void setCardColors(Color fill, Color stroke) {
            this.fill = fill;
            this.stroke = stroke;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableAA(g2);
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), radius, radius));
            if (stroke != null) {
                g2.setColor(stroke);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, radius, radius));
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ── StudioToggle (replaces ugly JCheckBox) ───────────────────────
    @SuppressWarnings("serial")
    public static class StudioToggle extends JCheckBox {
        public StudioToggle(String text, boolean selected) {
            super(text, selected);
            setOpaque(false);
            setForeground(TEXT_PRIMARY);
            setFont(FONT_BODY);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(new EmptyBorder(3, 0, 3, 0));
            setIcon(new ToggleIcon(false));
            setSelectedIcon(new ToggleIcon(true));
            setIconTextGap(9);
        }

        private static class ToggleIcon implements Icon {
            private final boolean on;
            ToggleIcon(boolean on) { this.on = on; }
            @Override public int getIconWidth() { return 15; }
            @Override public int getIconHeight() { return 15; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                enableAA(g2);
                g2.setColor(on ? ACCENT : BG_INPUT);
                g2.fill(new RoundRectangle2D.Float(x, y, 15, 15, 3, 3));
                g2.setColor(on ? ACCENT : BORDER_STRONG);
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, 14f, 14f, 3, 3));
                if (on) {
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D chk = new Path2D.Float();
                    chk.moveTo(x + 3.5f, y + 7.8f);
                    chk.lineTo(x + 6.4f, y + 10.7f);
                    chk.lineTo(x + 11.6f, y + 4.6f);
                    g2.draw(chk);
                }
                g2.dispose();
            }
        }
    }

    // ── StudioComboBox ───────────────────────────────────────────────
    public static <T> JComboBox<T> createComboBox(T[] items, T selected) {
        JComboBox<T> cb = new JComboBox<>(items);
        cb.setSelectedItem(selected);
        cb.setFont(FONT_BODY);
        cb.setForeground(TEXT_PRIMARY);
        cb.setBackground(BG_INPUT);
        cb.setFocusable(false);
        cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cb.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, false),
                new EmptyBorder(2, 8, 2, 2)));
        cb.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                l.setFont(FONT_BODY);
                l.setBorder(new EmptyBorder(5, 8, 5, 8));
                if (isSelected) {
                    l.setBackground(ACCENT);
                    l.setForeground(Color.WHITE);
                } else {
                    l.setBackground(BG_CARD);
                    l.setForeground(TEXT_PRIMARY);
                }
                return l;
            }
        });
        cb.setUI(new BasicComboBoxUI() {
            @Override
            protected JButton createArrowButton() {
                JButton btn = new JButton(new VectorIcon(IconKind.CHEVRON_DOWN, 12, TEXT_SECONDARY));
                btn.setBorder(new EmptyBorder(0, 2, 0, 4));
                btn.setContentAreaFilled(false);
                btn.setFocusPainted(false);
                return btn;
            }
            @Override
            protected ComboPopup createPopup() {
                BasicComboPopup popup = new BasicComboPopup(comboBox);
                popup.setBorder(BorderFactory.createLineBorder(BORDER_STRONG, 1));
                return popup;
            }
            @Override
            public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
                g.setColor(BG_INPUT);
                g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }
        });
        cb.setPreferredSize(new Dimension(126, 28));
        return cb;
    }

    // ── StudioSpinner (clean dark numeric input with - / + steppers) ─
    public static JSpinner createSpinner(double val, double min, double max, double step) {
        JSpinner sp = new JSpinner(new SpinnerNumberModel(val, min, max, step));
        sp.setBorder(BorderFactory.createLineBorder(BORDER, 1, false));
        sp.setBackground(BG_INPUT);
        sp.setPreferredSize(new Dimension(100, 28));

        JSpinner.NumberEditor ed = new JSpinner.NumberEditor(sp, step < 1.0 ? "0.##" : "0.#");
        sp.setEditor(ed);
        JFormattedTextField tf = ed.getTextField();
        tf.setBackground(BG_INPUT);
        tf.setForeground(TEXT_PRIMARY);
        tf.setCaretColor(ACCENT_HOVER);
        tf.setFont(FONT_BODY);
        tf.setHorizontalAlignment(SwingConstants.RIGHT);
        tf.setBorder(new EmptyBorder(0, 4, 0, 8));
        DecimalFormat fmt = ed.getFormat();
        fmt.setGroupingUsed(false);

        for (Component comp : sp.getComponents()) {
            if (comp instanceof JButton b) {
                boolean isNext = "Spinner.nextButton".equals(b.getName());
                b.setBackground(BG_CARD);
                b.setForeground(TEXT_MUTED);
                b.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, BORDER));
                b.setFocusPainted(false);
                b.setIcon(new VectorIcon(isNext ? IconKind.CHEVRON_DOWN : IconKind.CHEVRON_DOWN, 0, TEXT_MUTED));
                b.setPreferredSize(new Dimension(18, 13));
                b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            }
        }
        return sp;
    }

    // ── StudioScrollBarUI ────────────────────────────────────────────
    public static void styleScrollPane(JScrollPane sp) {
        sp.setBorder(null);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(7, 0));
        sp.getVerticalScrollBar().setOpaque(false);
        sp.getHorizontalScrollBar().setUI(new DarkScrollBarUI());
        sp.getHorizontalScrollBar().setPreferredSize(new Dimension(0, 7));
    }

    private static class DarkScrollBarUI extends BasicScrollBarUI {
        @Override protected void configureScrollBarColors() {
            thumbColor = new Color(78, 78, 78);
            trackColor = BG_PANEL;
        }
        @Override protected JButton createDecreaseButton(int orientation) { return zeroBtn(); }
        @Override protected JButton createIncreaseButton(int orientation) { return zeroBtn(); }
        private JButton zeroBtn() {
            JButton b = new JButton();
            b.setPreferredSize(new Dimension(0, 0));
            return b;
        }
        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r) {
            // Transparent subtle track
        }
        @Override protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
            if (r.isEmpty() || !scrollbar.isEnabled()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            enableAA(g2);
            g2.setColor(isThumbRollover() ? BORDER_STRONG : thumbColor);
            g2.fill(new RoundRectangle2D.Float(r.x + 1, r.y + 2, Math.max(3, r.width - 2), Math.max(8, r.height - 4), 6, 6));
            g2.dispose();
        }
    }

    // ── StudioSegmentedControl ───────────────────────────────────────
    @SuppressWarnings("serial")
    public static class StudioSegmentedControl extends JPanel {
        private final String[] labels;
        private int selectedIndex = 0;
        private final java.util.function.IntConsumer onChange;
        private final JButton[] buttons;

        public StudioSegmentedControl(String[] labels, java.util.function.IntConsumer onChange) {
            this.labels = labels;
            this.onChange = onChange;
            this.buttons = new JButton[labels.length];
            setLayout(new GridLayout(1, labels.length, 2, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(2, 2, 2, 2));
            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                JButton b = new JButton(labels[i]) {
                    @Override protected void paintComponent(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        enableAA(g2);
                        if (selectedIndex == idx) {
                            g2.setColor(BG_CARD_HOVER);
                            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 3, 3));
                            g2.setColor(BORDER_STRONG);
                            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 3, 3));
                        }
                        g2.dispose();
                        super.paintComponent(g);
                    }
                };
                b.setFont(FONT_SMALL_BOLD);
                b.setMargin(new Insets(0, 4, 0, 4));
                b.setFocusPainted(false);
                b.setBorderPainted(false);
                b.setContentAreaFilled(false);
                b.setOpaque(false);
                b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                b.setForeground(i == 0 ? TEXT_PRIMARY : TEXT_MUTED);
                b.addActionListener(e -> setSelectedIndex(idx, true));
                buttons[i] = b;
                add(b);
            }
            setPreferredSize(new Dimension(labels.length * 88, 30));
        }

        public void setSelectedIndex(int idx, boolean fire) {
            if (idx < 0 || idx >= labels.length) return;
            selectedIndex = idx;
            for (int i = 0; i < buttons.length; i++) {
                buttons[i].setForeground(i == idx ? TEXT_PRIMARY : TEXT_MUTED);
            }
            repaint();
            if (fire && onChange != null) onChange.accept(idx);
        }

        public int getSelectedIndex() { return selectedIndex; }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            enableAA(g2);
            g2.setColor(BG_INPUT);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 4, 4));
            g2.setColor(BORDER);
            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 4, 4));
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // ── CollapsibleSection ───────────────────────────────────────────
    @SuppressWarnings("serial")
    public static class CollapsibleSection extends JPanel {
        private boolean expanded;
        private final JPanel body;
        private final JLabel chevron;

        public CollapsibleSection(String title, IconKind icon, boolean initiallyExpanded) {
            this.expanded = initiallyExpanded;
            setLayout(new BorderLayout());
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);

            JPanel hdr = new JPanel(new BorderLayout(8, 0)) {
                private boolean hover = false;
                {
                    setOpaque(false);
                    setBorder(new EmptyBorder(8, 10, 8, 10));
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    addMouseListener(new MouseAdapter() {
                        @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                        @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                        @Override public void mouseClicked(MouseEvent e) { toggle(); }
                    });
                }
                @Override protected void paintComponent(Graphics g) {
                    if (hover) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        enableAA(g2);
                        g2.setColor(BG_CARD_HOVER);
                        g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 7, 7));
                        g2.dispose();
                    }
                    super.paintComponent(g);
                }
            };

            JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
            left.setOpaque(false);
            if (icon != null) left.add(new JLabel(new VectorIcon(icon, 12, TEXT_MUTED)));
            JLabel lbl = new JLabel(title.toUpperCase());
            lbl.setFont(FONT_MICRO);
            lbl.setForeground(TEXT_SECONDARY);
            left.add(lbl);

            chevron = new JLabel(new VectorIcon(expanded ? IconKind.CHEVRON_DOWN : IconKind.CHEVRON_RIGHT, 12, TEXT_MUTED));
            hdr.add(left, BorderLayout.WEST);
            hdr.add(chevron, BorderLayout.EAST);

            body = new JPanel();
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setOpaque(false);
            body.setBorder(new EmptyBorder(2, 10, 10, 10));
            body.setVisible(expanded);

            add(hdr, BorderLayout.NORTH);
            add(body, BorderLayout.CENTER);
        }

        public JPanel getBody() { return body; }

        public void toggle() {
            expanded = !expanded;
            body.setVisible(expanded);
            chevron.setIcon(new VectorIcon(expanded ? IconKind.CHEVRON_DOWN : IconKind.CHEVRON_RIGHT, 12, TEXT_MUTED));
            revalidate();
            repaint();
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }
    }

    // ── Form Row helper ──────────────────────────────────────────────
    public static JPanel formRow(String label, JComponent control) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        row.setPreferredSize(new Dimension(250, 30));
        JLabel l = new JLabel(label);
        l.setFont(FONT_SMALL);
        l.setForeground(TEXT_SECONDARY);
        l.setBorder(new EmptyBorder(0, 0, 0, 6));
        row.add(l, BorderLayout.CENTER);
        row.add(control, BorderLayout.EAST);
        return row;
    }

    public static JSeparator hairline() {
        JSeparator s = new JSeparator();
        s.setForeground(BORDER);
        s.setBackground(BORDER);
        s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return s;
    }

    // ── Live System & Per-User Font Auto-Loader + Watcher ────────────
    private static final java.util.Set<String> REGISTERED_FONT_FILES = new java.util.HashSet<>();
    private static final java.util.List<java.lang.ref.WeakReference<JComboBox<String>>> LIVE_FONT_COMBOS = new java.util.ArrayList<>();

    /**
     * Scans Windows system fonts, per-user LocalAppData fonts, and ~/.sticker_studio_pro/fonts
     * for newly installed .ttf / .otf files and registers them live without restarting Java.
     * Returns the list of newly loaded font family names.
     */
    public static java.util.List<String> scanAndRegisterNewFonts() {
        java.util.List<String> addedFamilies = new java.util.ArrayList<>();
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        String localApp = System.getenv("LOCALAPPDATA");
        String windir = System.getenv("WINDIR");
        java.util.List<java.io.File> dirs = new java.util.ArrayList<>();
        if (localApp != null && !localApp.isBlank()) {
            dirs.add(new java.io.File(localApp, "Microsoft\\Windows\\Fonts"));
        }
        dirs.add(new java.io.File(System.getProperty("user.home"), ".sticker_studio_pro\\fonts"));
        if (windir != null && !windir.isBlank()) {
            dirs.add(new java.io.File(windir, "Fonts"));
        }
        for (java.io.File d : dirs) {
            if (!d.isDirectory()) continue;
            java.io.File[] files = d.listFiles((dir, n) -> {
                String ln = n.toLowerCase(java.util.Locale.US);
                return ln.endsWith(".ttf") || ln.endsWith(".otf");
            });
            if (files == null) continue;
            for (java.io.File f : files) {
                String key = f.getAbsolutePath().toLowerCase(java.util.Locale.US) + "|" + f.length() + "|" + f.lastModified();
                if (!REGISTERED_FONT_FILES.add(key)) continue;
                try {
                    Font created = Font.createFont(Font.TRUETYPE_FONT, f);
                    String fam = created.getFamily();
                    if (ge.registerFont(created) && fam != null && !fam.isBlank() && !addedFamilies.contains(fam)) {
                        addedFamilies.add(fam);
                    }
                } catch (Exception ignored) {
                    // Skip unreadable / non-TrueType system font files gracefully
                }
            }
        }
        if (!addedFamilies.isEmpty()) {
            SwingUtilities.invokeLater(StudioTheme::refreshAllFontCombos);
        }
        return addedFamilies;
    }

    public static void refreshAllFontCombos() {
        String[] fonts = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        java.util.Iterator<java.lang.ref.WeakReference<JComboBox<String>>> it = LIVE_FONT_COMBOS.iterator();
        while (it.hasNext()) {
            JComboBox<String> cb = it.next().get();
            if (cb == null) { it.remove(); continue; }
            Object cur = cb.getSelectedItem();
            cb.setModel(new DefaultComboBoxModel<>(fonts));
            if (cur != null) cb.setSelectedItem(cur);
        }
    }

    public static JComboBox<String> createFontComboBox() {
        String[] fonts = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        String def = java.util.Arrays.stream(fonts)
                .filter(f -> f.equalsIgnoreCase("Segoe UI"))
                .findFirst()
                .orElse(fonts.length > 0 ? fonts[0] : "SansSerif");
        JComboBox<String> cb = createComboBox(fonts, def);
        LIVE_FONT_COMBOS.add(new java.lang.ref.WeakReference<>(cb));
        cb.setFocusable(true); // Allow arrow keys (Up/Down/PgUp/PgDn) to scroll and preview fonts live
        cb.setPreferredSize(new Dimension(168, 28));
        cb.setMaximumRowCount(14);
        cb.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                cb.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(ACCENT, 1, false),
                        new EmptyBorder(2, 8, 2, 2)));
            }
            @Override public void focusLost(FocusEvent e) {
                cb.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER, 1, false),
                        new EmptyBorder(2, 8, 2, 2)));
            }
        });
        cb.addMouseWheelListener(e -> {
            int next = Math.max(0, Math.min(cb.getItemCount() - 1, cb.getSelectedIndex() + e.getWheelRotation()));
            if (next != cb.getSelectedIndex()) cb.setSelectedIndex(next);
        });
        cb.setRenderer(new DefaultListCellRenderer() {
            private static final long serialVersionUID = 1L;
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                String fam = value != null ? value.toString() : "SansSerif";
                l.setFont(new Font(fam, Font.PLAIN, 13));
                l.setBorder(new EmptyBorder(4, 8, 4, 8));
                l.setBackground(isSelected ? ACCENT : BG_CARD);
                l.setForeground(isSelected ? Color.WHITE : TEXT_PRIMARY);
                return l;
            }
        });
        return cb;
    }

    // ── StudioColorPicker (Swatch + Editable HEX + Palette Popup) ────
    @SuppressWarnings("serial")
    public static class ColorPickerField extends JPanel {
        private static final Color[] PALETTE = {
                new Color(0, 0, 0), new Color(64, 64, 64), new Color(128, 128, 128), new Color(192, 192, 192), new Color(255, 255, 255), new Color(254, 243, 199),
                new Color(220, 38, 38), new Color(239, 68, 68), new Color(249, 115, 22), new Color(245, 158, 11), new Color(234, 179, 8), new Color(163, 230, 53),
                new Color(16, 185, 129), new Color(5, 150, 105), new Color(6, 182, 212), new Color(38, 128, 235), new Color(37, 99, 235), new Color(67, 56, 202),
                new Color(124, 58, 237), new Color(168, 85, 247), new Color(217, 70, 239), new Color(236, 72, 153), new Color(244, 63, 94), new Color(120, 53, 15)
        };

        private Color color;
        private final JButton swatch;
        private final JTextField hexField;
        private final java.util.List<Runnable> listeners = new java.util.ArrayList<>();

        public ColorPickerField(Color initial) {
            this.color = initial != null ? initial : Color.WHITE;
            setLayout(new BorderLayout(5, 0));
            setOpaque(false);
            setPreferredSize(new Dimension(118, 28));

            swatch = new JButton() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    enableAA(g2);
                    g2.setColor(color);
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 4, 4));
                    g2.setColor(BORDER_STRONG);
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 4, 4));
                    g2.dispose();
                }
            };
            swatch.setPreferredSize(new Dimension(28, 28));
            swatch.setBorderPainted(false);
            swatch.setContentAreaFilled(false);
            swatch.setFocusPainted(false);
            swatch.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            swatch.setToolTipText("Open color palette");
            swatch.addActionListener(e -> showPalettePopup());

            hexField = new JTextField(toHex(this.color));
            hexField.setBackground(BG_INPUT);
            hexField.setForeground(TEXT_PRIMARY);
            hexField.setCaretColor(ACCENT_HOVER);
            hexField.setFont(FONT_SMALL_BOLD);
            hexField.setHorizontalAlignment(SwingConstants.CENTER);
            hexField.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER, 1, false),
                    new EmptyBorder(2, 4, 2, 4)));
            hexField.setToolTipText("Enter HEX color code (e.g. #FF5733) and press Enter");
            hexField.addActionListener(e -> applyHexText());
            hexField.addFocusListener(new FocusAdapter() {
                @Override public void focusLost(FocusEvent e) { applyHexText(); }
            });

            add(swatch, BorderLayout.WEST);
            add(hexField, BorderLayout.CENTER);
        }

        public Color getColor() { return color; }

        public void setColor(Color c) {
            if (c == null) return;
            this.color = c;
            hexField.setText(toHex(c));
            swatch.repaint();
            for (Runnable r : listeners) r.run();
        }

        public void addChangeListener(Runnable r) { listeners.add(r); }

        private void applyHexText() {
            String raw = hexField.getText() == null ? "" : hexField.getText().trim();
            if (!raw.startsWith("#")) raw = "#" + raw;
            try {
                Color parsed = Color.decode(raw);
                setColor(parsed);
            } catch (NumberFormatException ignored) {
                hexField.setText(toHex(color));
            }
        }

        private void showPalettePopup() {
            JPopupMenu pop = new JPopupMenu();
            pop.setBackground(BG_PANEL);
            pop.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(BORDER_STRONG, 1),
                    new EmptyBorder(8, 8, 8, 8)));

            JPanel grid = new JPanel(new GridLayout(4, 6, 4, 4));
            grid.setOpaque(false);
            for (Color c : PALETTE) {
                JButton sw = new JButton() {
                    @Override protected void paintComponent(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        enableAA(g2);
                        g2.setColor(c);
                        g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 3, 3));
                        g2.setColor(c.equals(color) ? ACCENT_HOVER : BORDER);
                        g2.setStroke(new BasicStroke(c.equals(color) ? 2f : 1f));
                        g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 3, 3));
                        g2.dispose();
                    }
                };
                sw.setPreferredSize(new Dimension(24, 24));
                sw.setBorderPainted(false);
                sw.setContentAreaFilled(false);
                sw.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                sw.setToolTipText(toHex(c));
                sw.addActionListener(e -> { setColor(c); pop.setVisible(false); });
                grid.add(sw);
            }

            StudioButton btnMore = new StudioButton("More Colors…", null, ButtonVariant.SECONDARY);
            btnMore.setFont(FONT_SMALL_BOLD);
            btnMore.setPreferredSize(new Dimension(164, 26));
            btnMore.addActionListener(e -> {
                pop.setVisible(false);
                Color picked = JColorChooser.showDialog(this, "Pick Custom Color", color);
                if (picked != null) setColor(picked);
            });

            JPanel wrap = new JPanel(new BorderLayout(0, 8));
            wrap.setOpaque(false);
            wrap.add(grid, BorderLayout.CENTER);
            wrap.add(btnMore, BorderLayout.SOUTH);
            pop.add(wrap);
            pop.show(swatch, 0, swatch.getHeight() + 2);
        }

        public static String toHex(Color c) {
            return String.format("#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
        }
    }

    // ── StudioSlider ─────────────────────────────────────────────────
    public static JSlider createSlider(int min, int max, int value) {
        JSlider sl = new JSlider(min, max, value);
        sl.setOpaque(false);
        sl.setDoubleBuffered(true);
        sl.setFocusable(false);
        sl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sl.setUI(new javax.swing.plaf.basic.BasicSliderUI(sl) {
            @Override public void paintTrack(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_NORMALIZE);
                int cy = trackRect.y + trackRect.height / 2;
                g2.setColor(BG_INPUT);
                g2.fillRoundRect(trackRect.x, cy - 3, trackRect.width, 6, 6, 6);
                int fillW = thumbRect.x + thumbRect.width / 2 - trackRect.x;
                g2.setColor(ACCENT);
                g2.fillRoundRect(trackRect.x, cy - 3, Math.max(0, fillW), 6, 6, 6);
                g2.dispose();
            }
            @Override public void paintThumb(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_NORMALIZE);
                int cx = thumbRect.x + thumbRect.width / 2;
                int cy = thumbRect.y + thumbRect.height / 2;
                g2.setColor(Color.WHITE);
                g2.fillOval(cx - 7, cy - 7, 14, 14);
                g2.setColor(ACCENT_HOVER);
                g2.setStroke(new BasicStroke(1.6f));
                g2.drawOval(cx - 7, cy - 7, 14, 14);
                g2.dispose();
            }
            @Override public void paintFocus(Graphics g) {
                // Keep thumb crisp without dotted Metal focus halo
            }
        });
        return sl;
    }
}
