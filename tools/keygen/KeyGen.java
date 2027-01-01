import sticker.LicenseManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Seller-only unique machine-bound license key generator.
 * Kept outside java/src/sticker so it is NEVER packaged into StickerStudioPro.jar.
 * Automatically appends every issued key to output/customer_licenses.csv (gitignored).
 */
public class KeyGen {
    private static final Path LEDGER_FILE = Path.of("output", "customer_licenses.csv");

    public static void main(String[] args) {
        String customer = args.length > 0 && !args[0].isBlank() ? args[0].trim() : "USER";
        String machineId = (args.length > 1 && !args[1].isBlank() ? args[1].trim() : LicenseManager.getMachineId()).toUpperCase();
        String note = args.length > 2 && !args[2].isBlank() ? args[2].trim() : "";
        String key = LicenseManager.generateUniqueKey(customer, machineId);
        boolean valid = LicenseManager.verifyKeyForMachine(key, machineId) == null;
        int totalIssued = recordLicense(LEDGER_FILE, customer, machineId, key, note);

        System.out.println("============================================================");
        System.out.println(" Sticker Studio Pro — Unique Machine-Bound Key Generator");
        System.out.println("============================================================");
        System.out.println(" Customer Code : " + customer);
        System.out.println(" Machine ID    : " + machineId);
        System.out.println(" Unique Key    : " + key);
        if (!note.isEmpty()) {
            System.out.println(" Note          : " + note);
        }
        System.out.println(" Valid Here    : " + valid);
        if (totalIssued >= 0) {
            System.out.println(" Total Issued  : " + totalIssued + " customer key(s) logged");
            System.out.println(" Ledger File   : " + LEDGER_FILE.toAbsolutePath());
        }
        System.out.println("============================================================");
    }

    static int recordLicense(Path ledger, String customer, String machineId, String key, String note) {
        try {
            if (ledger.getParent() != null) {
                Files.createDirectories(ledger.getParent());
            }
            boolean exists = Files.exists(ledger) && Files.size(ledger) > 0;
            StringBuilder sb = new StringBuilder();
            if (!exists) {
                sb.append("issued_at,customer,machine_id,license_key,note\n");
            }
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
            sb.append(csv(ts)).append(',')
              .append(csv(customer)).append(',')
              .append(csv(machineId)).append(',')
              .append(csv(key)).append(',')
              .append(csv(note)).append('\n');
            Files.writeString(ledger, sb.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            List<String> lines = Files.readAllLines(ledger, StandardCharsets.UTF_8);
            return Math.max(0, lines.size() - 1);
        } catch (IOException ex) {
            System.err.println("[WARN] Could not write license ledger: " + ex.getMessage());
            return -1;
        }
    }

    private static String csv(String s) {
        String clean = (s == null ? "" : s).replace("\r", " ").replace("\n", " ");
        return "\"" + clean.replace("\"", "\"\"") + "\"";
    }
}
