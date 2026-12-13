package tn.nutq.web.compte;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Base64;
import java.util.Locale;

/**
 * Mots de passe et codes de vérification : rien n'est jamais gardé en clair.
 * Mot de passe : PBKDF2-HMAC-SHA256 avec un sel aléatoire et une version indiquant la normalisation Unicode.
 */
public final class MotsDePasse {

    private static final int TOURS = 600_000;
    private static final String VERSION = "pbkdf2-nfc";
    private static final SecureRandom HASARD = new SecureRandom();

    private MotsDePasse() {
    }

    public static String hacher(String motDePasse) {
        byte[] sel = new byte[16];
        HASARD.nextBytes(sel);
        String normalise = Normalizer.normalize(motDePasse, Normalizer.Form.NFC);
        return VERSION + "$" + TOURS + "$" + b64(sel) + "$" + b64(pbkdf2(normalise, sel, TOURS));
    }

    /** Comparaison en temps constant. Faux si l'empreinte enregistrée est illisible. */
    public static boolean verifier(String motDePasse, String enregistre) {
        String[] parts = enregistre == null ? new String[0] : enregistre.split("\\$");
        if (motDePasse == null || motDePasse.length() > 1024 || parts.length != 4
                || (!VERSION.equals(parts[0]) && !"pbkdf2".equals(parts[0]))) {
            return false;
        }
        try {
            byte[] sel = Base64.getDecoder().decode(parts[2]);
            byte[] attendu = Base64.getDecoder().decode(parts[3]);
            int tours = Integer.parseInt(parts[1]);
            if (tours < 1 || tours > 5_000_000 || sel.length < 16 || attendu.length != 32) {
                return false;
            }
            String saisie = VERSION.equals(parts[0]) ? Normalizer.normalize(motDePasse, Normalizer.Form.NFC) : motDePasse;
            return MessageDigest.isEqual(attendu, pbkdf2(saisie, sel, tours));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static boolean ancienneEmpreinte(String empreinte) {
        // L'appelant a déjà vérifié le format et le mot de passe.
        String[] parts = empreinte.split("\\$");
        return !VERSION.equals(parts[0]) || Integer.parseInt(parts[1]) < TOURS;
    }

    /** Code de vérification à 6 chiffres, tiré au hasard. */
    public static String nouveauCode() {
        return String.format(Locale.ROOT, "%06d", HASARD.nextInt(1_000_000));
    }

    /** Empreinte d'un code, liée au compte : la base ne contient jamais le code lui-même. */
    public static String empreinteCode(long compteId, String code) {
        return hacher(compteId + ":" + code);
    }

    static boolean verifierCode(long compteId, String code, String empreinte) {
        if (empreinte.startsWith(VERSION + "$")) {
            return verifier(compteId + ":" + code, empreinte);
        }
        // Les codes émis par la version précédente restent utilisables jusqu'à leur expiration.
        try {
            byte[] e = MessageDigest.getInstance("SHA-256").digest((compteId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(b64(e).getBytes(StandardCharsets.US_ASCII), empreinte.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] pbkdf2(String motDePasse, byte[] sel, int tours) {
        try {
            PBEKeySpec spec = new PBEKeySpec(motDePasse.toCharArray(), sel, tours, 256);
            try {
                return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            } finally {
                spec.clearPassword();
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String b64(byte[] octets) {
        return Base64.getEncoder().withoutPadding().encodeToString(octets);
    }
}
