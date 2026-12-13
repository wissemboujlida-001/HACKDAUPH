package tn.nutq.web.compte;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/** TOTP à six chiffres compatible avec les applications d'authentification (RFC 6238). */
final class Totp {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom ALEA = new SecureRandom();

    private Totp() {}

    static String nouvelleCle() {
        StringBuilder cle = new StringBuilder(32);
        for (int i = 0; i < 32; i++) {
            cle.append(BASE32.charAt(ALEA.nextInt(32)));
        }
        return cle.toString();
    }

    /** La clé d'enrôlement contient exactement 32 caractères Base32 (160 bits). */
    private static byte[] decoder(String cle) {
        if (cle.length() != 32) throw new IllegalArgumentException("Clé TOTP illisible.");
        byte[] octets = new byte[20];
        int index = 0, accumulation = 0, bits = 0;
        for (char c : cle.toCharArray()) {
            int chiffre = BASE32.indexOf(c);
            if (chiffre < 0) throw new IllegalArgumentException("Clé TOTP illisible.");
            accumulation = (accumulation << 5) | chiffre;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                octets[index++] = (byte) (accumulation >> bits);
            }
        }
        return octets;
    }

    static String code(String cle, long periode) {
        try {
            Mac hmac = Mac.getInstance("HmacSHA1");
            hmac.init(new SecretKeySpec(decoder(cle), "HmacSHA1"));
            byte[] somme = hmac.doFinal(ByteBuffer.allocate(8).putLong(periode).array());
            int decalage = somme[somme.length - 1] & 15;
            int nombre = ByteBuffer.wrap(somme, decalage, 4).getInt() & Integer.MAX_VALUE;
            return String.format(Locale.ROOT, "%06d", nombre % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static long periodeValide(String cle, String saisie, long maintenant, long derniere) {
        if (!saisie.matches("[0-9]{6}")) return -1;
        long courante = maintenant / 30;
        for (long p = courante + 1; p >= courante - 1 && p > derniere; p--) {
            if (MessageDigest.isEqual(code(cle, p).getBytes(StandardCharsets.US_ASCII),
                                      saisie.getBytes(StandardCharsets.US_ASCII))) return p;
        }
        return -1;
    }
}
