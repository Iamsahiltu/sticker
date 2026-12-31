package sticker;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * Reusable print-shop sheet preset model with built-in templates and
 * persistent user preset storage (.properties).
 */
public final class SheetPreset {
    public final String name;
    public final String sheetSizeKey;
    public final double widthMm;
    public final double heightMm;
    public final int dpi;
    public final double gapMm;
    public final double marginMm;
    public final double offsetMm;
    public final String vinylFinish;
    public final boolean registrationMarks;

    public SheetPreset(String name, String sheetSizeKey, double widthMm, double heightMm,
                       int dpi, double gapMm, double marginMm, double offsetMm,
                       String vinylFinish, boolean registrationMarks) {
        this.name = name;
        this.sheetSizeKey = sheetSizeKey;
        this.widthMm = widthMm;
        this.heightMm = heightMm;
        this.dpi = dpi;
        this.gapMm = gapMm;
        this.marginMm = marginMm;
        this.offsetMm = offsetMm;
        this.vinylFinish = vinylFinish;
        this.registrationMarks = registrationMarks;
    }

    public static List<SheetPreset> builtInPresets() {
        return Collections.unmodifiableList(Arrays.asList(
                new SheetPreset("12x18 Glossy Die-Cut", "12x18", 304.8, 457.2, 300, 5.0, 10.0, 2.0, "Glossy", true),
                new SheetPreset("12x18 Matte Kiss-Cut", "12x18", 304.8, 457.2, 300, 4.0, 10.0, 1.5, "Matte", true),
                new SheetPreset("A4 Vinyl Sticker Sheet", "A4", 210.0, 297.0, 300, 4.0, 8.0, 2.0, "Normal", true),
                new SheetPreset("A4 Holographic Badges", "A4", 210.0, 297.0, 300, 5.0, 8.0, 2.5, "Holographic", true),
                new SheetPreset("A3 Production Press", "A3", 297.0, 420.0, 300, 5.0, 10.0, 2.0, "Matte", true),
                new SheetPreset("US Letter Craft Sheet", "Letter", 215.9, 279.4, 300, 4.0, 8.0, 2.0, "Normal", true)
        ));
    }

    public static void saveUserPresets(List<SheetPreset> presets, File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        Properties p = new Properties();
        p.setProperty("count", String.valueOf(presets.size()));
        for (int i = 0; i < presets.size(); i++) {
            SheetPreset s = presets.get(i);
            String k = "preset." + i + ".";
            p.setProperty(k + "name", s.name);
            p.setProperty(k + "sizeKey", s.sheetSizeKey);
            p.setProperty(k + "wMm", Double.toString(s.widthMm));
            p.setProperty(k + "hMm", Double.toString(s.heightMm));
            p.setProperty(k + "dpi", Integer.toString(s.dpi));
            p.setProperty(k + "gapMm", Double.toString(s.gapMm));
            p.setProperty(k + "marginMm", Double.toString(s.marginMm));
            p.setProperty(k + "offsetMm", Double.toString(s.offsetMm));
            p.setProperty(k + "finish", s.vinylFinish);
            p.setProperty(k + "marks", Boolean.toString(s.registrationMarks));
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            p.store(fos, "Sticker Studio Pro v2.0 — User Sheet Presets");
        }
    }

    public static List<SheetPreset> loadUserPresets(File file) throws IOException {
        if (file == null || !file.exists()) {
            return new ArrayList<>();
        }
        Properties p = new Properties();
        try (FileInputStream fis = new FileInputStream(file)) {
            p.load(fis);
        }
        int count = Integer.parseInt(p.getProperty("count", "0"));
        List<SheetPreset> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String k = "preset." + i + ".";
            out.add(new SheetPreset(
                    p.getProperty(k + "name", "Custom " + (i + 1)),
                    p.getProperty(k + "sizeKey", "Custom"),
                    Double.parseDouble(p.getProperty(k + "wMm", "210.0")),
                    Double.parseDouble(p.getProperty(k + "hMm", "297.0")),
                    Integer.parseInt(p.getProperty(k + "dpi", "300")),
                    Double.parseDouble(p.getProperty(k + "gapMm", "5.0")),
                    Double.parseDouble(p.getProperty(k + "marginMm", "10.0")),
                    Double.parseDouble(p.getProperty(k + "offsetMm", "2.0")),
                    p.getProperty(k + "finish", "Normal"),
                    Boolean.parseBoolean(p.getProperty(k + "marks", "true"))
            ));
        }
        return out;
    }

    @Override
    public String toString() {
        return name + " (" + sheetSizeKey + ", " + dpi + " DPI, " + vinylFinish + ")";
    }
}
