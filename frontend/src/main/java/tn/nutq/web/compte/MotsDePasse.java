package tn.nutq.web.compte;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Mots de passe et codes de vérification : rien n'est jamais gardé en clair.
 * Mot de passe : PBKDF2-HMAC-SHA256 avec un sel aléatoire, enregistré sous la forme « pbkdf2$tours$sel$empreinte ».
 */
public final class MotsDePasse {

    private static final int TOURS = 60_000;
    private static final SecureRandom HASARD = new SecureRandom();

    private MotsDePasse() {
    }

    public static String hacher(String motDePasse) {
        byte[] sel = new byte[16];
        HASARD.nextBytes(sel);
        return "pbkdf2$" + TOURS + "$" + b64(sel) + "$" + b64(pbkdf2(motDePasse, sel, TOURS));
    }

    /** Comparaison en temps constant. Faux si l'empreinte enregistrée est illisible. */
    public static boolean verifier(String motDePasse, String enregistre) {
        String[] parts = enregistre == null ? new String[0] : enregistre.split("\\$");
        if (parts.length != 4 || !"pbkdf2".equals(parts[0])) {
            return false;
        }
        try {
            byte[] sel = Base64.getDecoder().decode(parts[2]);
            byte[] attendu = Base64.getDecoder().decode(parts[3]);
            return MessageDigest.isEqual(attendu, pbkdf2(motDePasse, sel, Integer.parseInt(parts[1])));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Code de vérification à 6 chiffres, tiré au hasard. */
    public static String nouveauCode() {
        return String.format("%06d", HASARD.nextInt(1_000_000));
    }

    /** Empreinte d'un code, liée au compte : la base ne contient jamais le code lui-même. */
    public static String empreinteCode(long compteId, String code) {
        try {
            byte[] e = MessageDigest.getInstance("SHA-256").digest((compteId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return b64(e);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static boolean memeEmpreinte(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] pbkdf2(String motDePasse, byte[] sel, int tours) {
        try {
            PBEKeySpec spec = new PBEKeySpec(motDePasse.toCharArray(), sel, tours, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String b64(byte[] octets) {
        return Base64.getEncoder().withoutPadding().encodeToString(octets);
    }
}
