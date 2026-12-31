package sticker;

import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Headless print-and-cut preflight validator for Sticker Studio Pro.
 * Detects out-of-bounds cutlines, safe-margin intrusions, overlapping sticker
 * bounding boxes, missing contours, and low-DPI sheet exports before printing.
 */
public final class PreflightChecker {
    public enum Severity {
        OK, WARN, ERROR
    }

    public static final class Issue {
        public final Severity severity;
        public final int pageIndex; // 0-based, or -1 for sheet-wide
        public final String message;

        public Issue(Severity severity, int pageIndex, String message) {
            this.severity = severity;
            this.pageIndex = pageIndex;
            this.message = message;
        }

        @Override
        public String toString() {
            String where = pageIndex >= 0 ? ("Page " + (pageIndex + 1) + ": ") : "";
            return "[" + severity + "] " + where + message;
        }
    }

    public static final class Report {
        public final List<Issue> issues;
        public final int errorCount;
        public final int warnCount;
        public final int totalCutlines;

        public Report(List<Issue> issues, int totalCutlines) {
            this.issues = Collections.unmodifiableList(new ArrayList<>(issues));
            this.totalCutlines = totalCutlines;
            int errs = 0;
            int warns = 0;
            for (Issue i : issues) {
                if (i.severity == Severity.ERROR) errs++;
                else if (i.severity == Severity.WARN) warns++;
            }
            this.errorCount = errs;
            this.warnCount = warns;
        }

        public boolean isReadyToPrint() {
            return errorCount == 0 && warnCount == 0;
        }

        public boolean hasErrors() {
            return errorCount > 0;
        }

        public String formatSummary() {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US,
                    "Preflight Summary — Cutlines: %d | Errors: %d | Warnings: %d%n",
                    totalCutlines, errorCount, warnCount));
            if (issues.isEmpty()) {
                sb.append("[OK] All pages passed print-and-cut preflight checks.");
            } else {
                for (Issue i : issues) {
                    sb.append(i).append('\n');
                }
            }
            return sb.toString().trim();
        }
    }

    private PreflightChecker() {}

    public static Report checkSheets(List<StickerEngine.SheetPage> pages, int dpi, double safeMarginMm) {
        List<Issue> issues = new ArrayList<>();
        int totalPolys = 0;

        if (dpi < 150) {
            issues.add(new Issue(Severity.ERROR, -1,
                    "Print DPI is very low (" + dpi + " DPI). Use 300 DPI or higher for crisp sticker prints."));
        } else if (dpi < 250) {
            issues.add(new Issue(Severity.WARN, -1,
                    "Print DPI is " + dpi + " DPI. 300 DPI is recommended for commercial vinyl printing."));
        }

        if (pages == null || pages.isEmpty()) {
            issues.add(new Issue(Severity.ERROR, -1, "No sheet pages to validate."));
            return new Report(issues, 0);
        }

        double marginPx = Math.max(0.0, safeMarginMm) * dpi / 25.4;

        for (int p = 0; p < pages.size(); p++) {
            StickerEngine.SheetPage page = pages.get(p);
            if (page == null || page.sheetImg == null) {
                issues.add(new Issue(Severity.ERROR, p, "Sheet image is missing or empty."));
                continue;
            }
            if (page.sheetPolys == null || page.sheetPolys.isEmpty()) {
                issues.add(new Issue(Severity.WARN, p, "No cutline paths detected on this page."));
                continue;
            }

            List<double[]> boxes = new ArrayList<>();
            for (int i = 0; i < page.sheetPolys.size(); i++) {
                List<Point2D.Double> poly = page.sheetPolys.get(i);
                if (poly == null || poly.size() < 3) {
                    issues.add(new Issue(Severity.WARN, p, "Cutline #" + (i + 1) + " has fewer than 3 points."));
                    continue;
                }
                totalPolys++;
                double[] b = StickerEngine.polyBounds(Collections.singletonList(poly));
                boxes.add(b);

                // Out of sheet bounds check
                if (b[0] < -1.0 || b[1] < -1.0 || b[2] > page.widthPx + 1.0 || b[3] > page.heightPx + 1.0) {
                    issues.add(new Issue(Severity.ERROR, p,
                            "Cutline #" + (i + 1) + " extends outside the sheet boundary."));
                } else if (marginPx > 0 && (b[0] < marginPx || b[1] < marginPx
                        || b[2] > page.widthPx - marginPx || b[3] > page.heightPx - marginPx)) {
                    issues.add(new Issue(Severity.WARN, p,
                            String.format(Locale.US,
                                    "Cutline #%d is closer than %.1f mm to the sheet edge.",
                                    (i + 1), safeMarginMm)));
                }
            }

            // Pairwise bounding-box overlap check (ignore tiny 1 px touching)
            for (int i = 0; i < boxes.size(); i++) {
                double[] a = boxes.get(i);
                for (int j = i + 1; j < boxes.size(); j++) {
                    double[] b = boxes.get(j);
                    boolean overlapX = a[0] + 1.0 < b[2] && a[2] - 1.0 > b[0];
                    boolean overlapY = a[1] + 1.0 < b[3] && a[3] - 1.0 > b[1];
                    if (overlapX && overlapY) {
                        issues.add(new Issue(Severity.WARN, p,
                                "Cutlines #" + (i + 1) + " and #" + (j + 1) + " bounding boxes overlap."));
                    }
                }
            }
        }

        return new Report(issues, totalPolys);
    }
}
