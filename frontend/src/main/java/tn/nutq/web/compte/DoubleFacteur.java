package tn.nutq.web.compte;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.nutq.web.model.Compte;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@Service
public class DoubleFacteur {
    public record Defi(Compte compte, String destination, int version, String nouvelleCle, long expire) {
        public boolean configuration() { return nouvelleCle != null; }
        public boolean expireMaintenant() { return Instant.now().getEpochSecond() >= expire; }
        private Defi remplacerAppareil() {
            return new Defi(compte, destination, version, Totp.nouvelleCle(), expire);
        }
    }

    public record Resultat(boolean confirme, String erreur, Defi remplacement, List<String> secours) {}
    private record Facteur(String secret, int version, long dernierePeriode, int essais, long bloqueJusqua) {}
    private static final SecureRandom ALEA = new SecureRandom();
    private final JdbcClient db;
    private final ClesTotp cles;

    public DoubleFacteur(JdbcClient db, ClesTotp cles) {
        this.db = db;
        this.cles = cles;
        db.sql("""
            CREATE TABLE IF NOT EXISTS facteur_totp (
                compte VARCHAR(120) PRIMARY KEY, secret VARCHAR(160), version INT NOT NULL DEFAULT 0,
                periode BIGINT NOT NULL DEFAULT -1, essais INT NOT NULL DEFAULT 0, bloque BIGINT NOT NULL DEFAULT 0
            )""").update();
        db.sql("""
            CREATE TABLE IF NOT EXISTS secours_totp (
                compte VARCHAR(120) NOT NULL REFERENCES facteur_totp(compte), empreinte VARCHAR(64) NOT NULL,
                PRIMARY KEY (compte, empreinte)
            )""").update();
    }

    public Defi commencer(Compte compte, String destination) {
        String id = compte.identifiant();
        var version = db.sql("SELECT version FROM facteur_totp WHERE compte = ?").param(id).query(Integer.class).optional();
        if (version.isEmpty()) {
            try {
                db.sql("INSERT INTO facteur_totp (compte) VALUES (?)").param(id).update();
            } catch (DuplicateKeyException ignore) { /* autre connexion simultanée */ }
            version = db.sql("SELECT version FROM facteur_totp WHERE compte = ?").param(id).query(Integer.class).optional();
        }
        int revision = version.orElseThrow();
        return new Defi(compte, destination, revision, revision == 0 ? Totp.nouvelleCle() : null,
            Instant.now().getEpochSecond() + 300);
    }

    /** Une ligne verrouillée par compte sérialise les essais, les codes à usage unique et l'enrôlement. */
    @Transactional
    public Resultat verifier(Defi defi, String saisie) {
        String id = defi.compte().identifiant();
        long maintenant = Instant.now().getEpochSecond();
        Facteur f = db.sql("SELECT secret, version, periode, essais, bloque FROM facteur_totp WHERE compte = ? FOR UPDATE")
            .param(id).query((r, i) -> new Facteur(r.getString(1), r.getInt(2), r.getLong(3), r.getInt(4), r.getLong(5))).single();
        if (defi.expireMaintenant() || f.version() != defi.version()) {
            return erreur("La demande a expiré. Reconnectez-vous.");
        }
        if (f.bloqueJusqua() > maintenant) return erreur("Trop d’essais. Réessayez dans dix minutes.");
        String code = saisie.strip();
        if (defi.configuration()) {
            long periode = Totp.periodeValide(defi.nouvelleCle(), code, maintenant, -1);
            if (periode >= 0) {
                boolean initial = db.sql("SELECT COUNT(*) FROM facteur_totp WHERE secret IS NOT NULL").query(Long.class).single() == 0;
                String secret = cles.chiffrer(defi.nouvelleCle(), id, initial);
                db.sql("UPDATE facteur_totp SET secret=?, version=version+1, periode=?, essais=0, bloque=0 WHERE compte=?")
                    .params(secret, periode, id).update();
                return new Resultat(true, null, null, renouvelerSecours(id));
            }
        } else if (code.matches("[0-9]{6}")) {
            long periode = Totp.periodeValide(cles.dechiffrer(f.secret(), id), code, maintenant, f.dernierePeriode());
            if (periode >= 0) {
                db.sql("UPDATE facteur_totp SET periode=?, essais=0, bloque=0 WHERE compte=?").params(periode, id).update();
                return new Resultat(true, null, null, List.of());
            }
        } else {
            String secours = code.replace("-", "").toLowerCase(Locale.ROOT);
            if (secours.matches("[0-9a-f]{24}") && db.sql("DELETE FROM secours_totp WHERE compte=? AND empreinte=?")
                    .params(id, empreinte(id, secours)).update() == 1) {
                db.sql("UPDATE facteur_totp SET essais=0, bloque=0 WHERE compte=?").param(id).update();
                return new Resultat(false, null, defi.remplacerAppareil(), List.of());
            }
        }
        int essais = f.essais() + 1;
        boolean blocage = essais >= 5;
        db.sql("UPDATE facteur_totp SET essais=?, bloque=? WHERE compte=?")
            .params(blocage ? 0 : essais, blocage ? maintenant + 600 : 0, id).update();
        return erreur(blocage ? "Trop d’essais. Réessayez dans dix minutes." : "Code incorrect ou déjà utilisé.");
    }

    private List<String> renouvelerSecours(String id) {
        db.sql("DELETE FROM secours_totp WHERE compte=?").param(id).update();
        List<String> codes = new ArrayList<>();
        for (int n = 0; n < 8; n++) {
            byte[] alea = new byte[12];
            ALEA.nextBytes(alea);
            String brut = HexFormat.of().formatHex(alea);
            db.sql("INSERT INTO secours_totp (compte, empreinte) VALUES (?, ?)").params(id, empreinte(id, brut)).update();
            codes.add(String.join("-", brut.substring(0,6), brut.substring(6,12), brut.substring(12,18), brut.substring(18)));
        }
        return List.copyOf(codes);
    }

    private static String empreinte(String id, String secours) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest((id + ":" + secours).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Resultat erreur(String message) {
        return new Resultat(false, message, null, List.of());
    }
}
