import sticker.LicenseManager;

/**
 * Seller-only unique machine-bound license key generator.
 * Kept outside java/src/sticker so it is NEVER packaged into StickerStudioPro.jar.
 */
public class KeyGen {
    public static void main(String[] args) {
        String customer = args.length > 0 && !args[0].isBlank() ? args[0] : "USER";
        String machineId = args.length > 1 && !args[1].isBlank() ? args[1] : LicenseManager.getMachineId();
        String key = LicenseManager.generateUniqueKey(customer, machineId);
        System.out.println("============================================================");
        System.out.println(" Sticker Studio Pro — Unique Machine-Bound Key Generator");
        System.out.println("============================================================");
        System.out.println(" Customer Code : " + customer);
        System.out.println(" Machine ID    : " + machineId.toUpperCase());
        System.out.println(" Unique Key    : " + key);
        System.out.println(" Valid Here    : " + (LicenseManager.verifyKeyForMachine(key, machineId) == null));
        System.out.println("============================================================");
    }
}
