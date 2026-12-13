package tn.nutq.web.compte;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tn.nutq.web.model.Compte;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Table « compte » de la base de données (H2 par défaut, voir spring.datasource.url).
 * identifiant : ce que la personne tape pour se connecter (son e-mail ou son téléphone) ;
 * cle : l'identifiant du Compte dans le site, qui relie le compte à ses patients.
 */
@Repository
public class ComptesEnBase {

    /** EMAIL ou TELEPHONE : où le code de vérification est envoyé. */
    public enum TypeContact { EMAIL, TELEPHONE }

    /** Une ligne de la table. Le mot de passe et le code ne sont que des empreintes. */
    public record Ligne(long id, String identifiant, String cle, String nom, Compte.Role role, String motDePasse,
                        String contact, TypeContact typeContact, boolean verifie, String code,
                        LocalDateTime codeExpire, int codeEssais, LocalDateTime codeEnvoye, boolean codeDemo,
                        LocalDateTime debutEnvois, int nombreEnvois) {

        public Compte compte() {
            return new Compte(cle, nom, role);
        }
    }

    private final JdbcClient base;

    public ComptesEnBase(JdbcClient base) {
        this.base = base;
        base.sql("""
            CREATE TABLE IF NOT EXISTS compte (
                id           BIGINT AUTO_INCREMENT PRIMARY KEY,
                identifiant  VARCHAR(80)  NOT NULL UNIQUE,
                cle          VARCHAR(80)  NOT NULL UNIQUE,
                nom          VARCHAR(80)  NOT NULL,
                role         VARCHAR(20)  NOT NULL,
                mot_de_passe VARCHAR(200) NOT NULL,
                contact      VARCHAR(80),
                type_contact VARCHAR(12),
                verifie      BOOLEAN      NOT NULL,
                code         VARCHAR(100),
                code_expire  TIMESTAMP,
                code_essais  INT          DEFAULT 0 NOT NULL,
                code_envoye  TIMESTAMP,
                cree_le      TIMESTAMP    NOT NULL
            )""").update();
        base.sql("ALTER TABLE compte ADD COLUMN IF NOT EXISTS code_demo BOOLEAN NOT NULL DEFAULT TRUE").update();
        base.sql("ALTER TABLE compte ADD COLUMN IF NOT EXISTS debut_envois TIMESTAMP").update();
        base.sql("ALTER TABLE compte ADD COLUMN IF NOT EXISTS nombre_envois INT NOT NULL DEFAULT 0").update();
    }

    /** Une ancienne saisie exacte garde son compte même si plusieurs anciennes formes se ressemblent. */
    public Optional<Ligne> parIdentifiant(String identifiant) {
        Optional<Ligne> exact = base.sql("SELECT * FROM compte WHERE LOWER(identifiant) = LOWER(:i)").param("i", identifiant)
            .query(ComptesEnBase::lire).optional();
        if (exact.isPresent()) return exact;
        return ContactTelephone.international(identifiant).flatMap(numero -> {
            List<Ligne> comptes = base.sql("SELECT * FROM compte WHERE identifiant IN (:formes)")
                .param("formes", ContactTelephone.anciennesFormes(numero)).query(ComptesEnBase::lire).list();
            return comptes.size() == 1 ? Optional.of(comptes.get(0)) : Optional.empty();
        });
    }

    /** Vrai si cet identifiant sert déjà à se connecter ou à relier des patients. */
    public boolean pris(String identifiant) {
        Optional<String> numero = ContactTelephone.international(identifiant);
        if (numero.isPresent()) {
            return base.sql("SELECT COUNT(*) FROM compte WHERE identifiant IN (:formes) OR cle IN (:formes)")
                .param("formes", ContactTelephone.anciennesFormes(numero.get())).query(Integer.class).single() > 0;
        }
        return base.sql("SELECT COUNT(*) FROM compte WHERE LOWER(identifiant) = LOWER(:i) OR LOWER(cle) = LOWER(:i)")
            .param("i", identifiant).query(Integer.class).single() > 0;
    }

    public void creer(String identifiant, String nom, Compte.Role role, String empreinte, String contact,
                      TypeContact type, boolean verifie) {
        base.sql("""
            INSERT INTO compte (identifiant, cle, nom, role, mot_de_passe, contact, type_contact, verifie, cree_le)
            VALUES (:i, :i, :n, :r, :m, :c, :t, :v, :d)""")
            .param("i", identifiant).param("n", nom).param("r", role.name()).param("m", empreinte)
            .param("c", contact).param("t", type == null ? null : type.name()).param("v", verifie)
            .param("d", LocalDateTime.now()).update();
    }

    /** Compte de démonstration : créé, ou remis à jour depuis application.properties à chaque démarrage. */
    public void comptesDeDemonstration(String cle, String identifiant, String nom, Compte.Role role, String empreinte) {
        int modifies = base.sql("UPDATE compte SET identifiant = :i, nom = :n, role = :r, mot_de_passe = :m, verifie = TRUE WHERE cle = :c")
            .param("i", identifiant).param("n", nom).param("r", role.name()).param("m", empreinte).param("c", cle).update();
        if (modifies == 0) {
            base.sql("""
                INSERT INTO compte (identifiant, cle, nom, role, mot_de_passe, verifie, cree_le)
                VALUES (:i, :c, :n, :r, :m, TRUE, :d)""")
                .param("i", identifiant).param("c", cle).param("n", nom).param("r", role.name()).param("m", empreinte)
                .param("d", LocalDateTime.now()).update();
        }
    }

    public void moderniserEmpreinte(long id, String precedente, String nouvelle) {
        base.sql("UPDATE compte SET mot_de_passe = :n WHERE id = :id AND mot_de_passe = :p")
            .param("id", id).param("p", precedente).param("n", nouvelle).update();
    }

    public Ligne verrouillerContact(long id) {
        return base.sql("SELECT * FROM compte WHERE id = ? FOR UPDATE").param(id).query(ComptesEnBase::lire).single();
    }

    public void nouveauCode(long id, String empreinte, LocalDateTime expire, LocalDateTime envoye,
                            boolean demo, LocalDateTime debutEnvois, int nombreEnvois) {
        base.sql("""
            UPDATE compte SET code = :e, code_expire = :x, code_essais = 0, code_envoye = :s,
                code_demo = :demo, debut_envois = :debut, nombre_envois = :nombre WHERE id = :id""")
            .param("e", empreinte).param("x", expire).param("s", envoye).param("demo", demo)
            .param("debut", debutEnvois).param("nombre", nombreEnvois).param("id", id).update();
    }

    public void essaiRate(long id) {
        base.sql("UPDATE compte SET code_essais = code_essais + 1 WHERE id = :id").param("id", id).update();
    }

    public void verifie(long id) {
        base.sql("UPDATE compte SET verifie = TRUE, code = NULL, code_expire = NULL, code_essais = 0 WHERE id = :id")
            .param("id", id).update();
    }

    private static Ligne lire(ResultSet rs, int numero) throws SQLException {
        String type = rs.getString("type_contact");
        return new Ligne(rs.getLong("id"), rs.getString("identifiant"), rs.getString("cle"), rs.getString("nom"),
            Compte.Role.valueOf(rs.getString("role")), rs.getString("mot_de_passe"), rs.getString("contact"),
            type == null ? null : TypeContact.valueOf(type), rs.getBoolean("verifie"), rs.getString("code"),
            rs.getObject("code_expire", LocalDateTime.class), rs.getInt("code_essais"),
            rs.getObject("code_envoye", LocalDateTime.class), rs.getBoolean("code_demo"),
            rs.getObject("debut_envois", LocalDateTime.class), rs.getInt("nombre_envois"));
    }
}
