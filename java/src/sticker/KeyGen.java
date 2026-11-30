package sticker;

public class KeyGen {
    public static void main(String[] args) {
        String customer = args.length > 0 ? String.join("", args) : "PROUSER";
        String key = LicenseManager.generateKey(customer);
        System.out.println("====================================================");
        System.out.println(" Sticker Studio Pro — Seller License Key Generator");
        System.out.println("====================================================");
        System.out.println(" Customer Code : " + customer);
        System.out.println(" License Key   : " + key);
        System.out.println(" Verified      : " + LicenseManager.verifyKey(key));
        System.out.println("====================================================");
    }
}
