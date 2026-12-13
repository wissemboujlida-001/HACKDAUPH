package tn.nutq.web.compte;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.ProfilOrthophoniste;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Table « fiche_orthophoniste » : le profil public qu'un orthophoniste remplit après avoir créé son compte.
 * Les parents de Nutq Plus le retrouvent dans le classement, même après un redémarrage du site.
 * compte : la clé du compte (Compte.identifiant()), jamais affichée.
 */
@Repository
@ConditionalOnProperty(name = "nutq.comptes.base", havingValue = "true", matchIfMissing = true)
public class OrthophonistesEnBase {

    /** Une fiche et le compte qui peut la modifier. */
    public record Fiche(Orthophoniste orthophoniste, String compte) {
    }

    /** Sépare les spécialités et les langues : elles viennent de listes fixes, sans ce signe. */
    private static final String SEPARATEUR = "|";

    /** Nom de la spécialité « Problèmes de lecture » dans les fiches déjà enregistrées. */
    private static final String ANCIEN_NOM_LECTURE = "Dyslexie et lecture";

    private final JdbcClient base;

    public OrthophonistesEnBase(JdbcClient base) {
        this.base = base;
        base.sql("""
            CREATE TABLE IF NOT EXISTS fiche_orthophoniste (
                numero       BIGINT AUTO_INCREMENT PRIMARY KEY,
                id           VARCHAR(40)   NOT NULL UNIQUE,
                compte       VARCHAR(80)   NOT NULL UNIQUE,
                nom          VARCHAR(80)   NOT NULL,
                ville        VARCHAR(60)   NOT NULL,
                debut        INT           NOT NULL,
                diplome      VARCHAR(120)  NOT NULL,
                specialites  VARCHAR(400)  NOT NULL,
                langues      VARCHAR(200)  NOT NULL,
                presentation VARCHAR(1000) NOT NULL,
                verifie      BOOLEAN       NOT NULL,
                modifie_le   TIMESTAMP     NOT NULL
            )""").update();
    }

    /** Dans l'ordre où elles ont été créées. */
    public List<Fiche> toutes() {
        return base.sql("SELECT * FROM fiche_orthophoniste ORDER BY numero").query(OrthophonistesEnBase::lire).list();
    }

    /** Fiche de démonstration : ajoutée au premier démarrage, jamais écrasée ensuite. */
    public void ajouterSiAbsente(Fiche fiche) {
        boolean existe = base.sql("SELECT COUNT(*) FROM fiche_orthophoniste WHERE id = :id OR compte = :c")
            .param("id", fiche.orthophoniste().id()).param("c", fiche.compte()).query(Integer.class).single() > 0;
        if (!existe) {
            enregistrer(fiche);
        }
    }

    /** Crée la fiche, ou la remplace si elle existe déjà. */
    public void enregistrer(Fiche fiche) {
        int modifiees = base.sql("""
                UPDATE fiche_orthophoniste SET compte = :c, nom = :n, ville = :v, debut = :d, diplome = :dip,
                    specialites = :s, langues = :l, presentation = :p, verifie = :ok, modifie_le = :le
                WHERE id = :id""")
            .params(valeurs(fiche)).update();
        if (modifiees == 0) {
            base.sql("""
                    INSERT INTO fiche_orthophoniste (id, compte, nom, ville, debut, diplome, specialites, langues,
                        presentation, verifie, modifie_le)
                    VALUES (:id, :c, :n, :v, :d, :dip, :s, :l, :p, :ok, :le)""")
                .params(valeurs(fiche)).update();
        }
    }

    private static Map<String, Object> valeurs(Fiche fiche) {
        Orthophoniste o = fiche.orthophoniste();
        ProfilOrthophoniste p = o.profil();
        return Map.ofEntries(
            Map.entry("id", o.id()), Map.entry("c", fiche.compte()),
            Map.entry("n", o.nom()), Map.entry("v", p.ville()),
            Map.entry("d", p.debut()), Map.entry("dip", p.diplome()),
            Map.entry("s", String.join(SEPARATEUR, p.specialites())),
            Map.entry("l", String.join(SEPARATEUR, p.langues())),
            Map.entry("p", p.presentation()), Map.entry("ok", o.verifie()),
            Map.entry("le", LocalDateTime.now()));
    }

    private static Fiche lire(ResultSet r, int ligne) throws SQLException {
        ProfilOrthophoniste profil = new ProfilOrthophoniste(r.getString("ville"), r.getInt("debut"), r.getString("diplome"),
            liste(r.getString("specialites")).stream()
                .map(s -> s.equals(ANCIEN_NOM_LECTURE) ? "Problèmes de lecture" : s)
                .filter(ProfilOrthophoniste.SPECIALITES::contains).distinct().toList(),
            liste(r.getString("langues")), r.getString("presentation"));
        return new Fiche(new Orthophoniste(r.getString("id"), r.getString("nom"), profil, r.getBoolean("verifie")),
            r.getString("compte"));
    }

    private static List<String> liste(String valeur) {
        return valeur.isEmpty() ? List.of() : Arrays.asList(valeur.split("\\" + SEPARATEUR));
    }
}
