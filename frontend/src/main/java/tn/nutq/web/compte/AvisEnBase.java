package tn.nutq.web.compte;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Avis;
import tn.nutq.web.model.Compte;
import tn.nutq.web.service.AvisService;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Avis des parents sur les orthophonistes, dans la table « avis ». Ils font le classement de la page
 * « Choisir un orthophoniste » : ils doivent survivre à un redémarrage du site.
 * parent : la clé du compte du parent, jamais affichée (elle révélerait qu'un enfant est suivi).
 */
@Service
@Primary
@ConditionalOnProperty(name = "nutq.comptes.base", havingValue = "true", matchIfMissing = true)
public class AvisEnBase implements AvisService {

    private final JdbcClient base;

    public AvisEnBase(JdbcClient base) {
        this.base = base;
        base.sql("""
            CREATE TABLE IF NOT EXISTS avis (
                numero        BIGINT AUTO_INCREMENT PRIMARY KEY,
                id            VARCHAR(36)   NOT NULL UNIQUE,
                orthophoniste VARCHAR(40)   NOT NULL,
                parent        VARCHAR(80)   NOT NULL,
                note          INT           NOT NULL,
                commentaire   VARCHAR(1000) NOT NULL,
                jour          DATE          NOT NULL,
                reponse       VARCHAR(1000) NOT NULL
            )""").update();
        if (base.sql("SELECT COUNT(*) FROM avis").query(Integer.class).single() == 0) {
            avisDeDemonstration();
        }
    }

    /** Les mêmes avis inventés que AvisDemo, ajoutés une seule fois, au premier démarrage. */
    private void avisDeDemonstration() {
        ajouter("o1", "", 4, 70, "Très bonne écoute. Les rendez-vous sont parfois difficiles à obtenir.",
            "Merci pour votre retour. J'ai ouvert de nouveaux créneaux le samedi matin.");
        ajouter("o2", "", 4, 52, "Séances sérieuses et conseils utiles pour la maison.", "");
        ajouter("o1", "", 5, 41, "Mon enfant y va avec le sourire.", "");
        ajouter("o1", "", 5, 23, "", "");
        ajouter("o3", "", 5, 20, "Très patiente avec les petits.", "");
        ajouter("o2", "", 3, 17, "Bon suivi, mais j'aurais aimé plus d'explications au début.", "");
        ajouter("o1", "parent2", 5, 6, "Elle explique tout clairement et nous donne des exercices simples à faire à la maison.", "");
    }

    private void ajouter(String orthophonisteId, String parent, int note, int ilYaJours, String commentaire, String reponse) {
        base.sql("""
                INSERT INTO avis (id, orthophoniste, parent, note, commentaire, jour, reponse)
                VALUES (:id, :o, :p, :n, :c, :j, :r)""")
            .param("id", UUID.randomUUID().toString()).param("o", orthophonisteId).param("p", parent)
            .param("n", note).param("c", commentaire).param("j", LocalDate.now().minusDays(ilYaJours))
            .param("r", reponse).update();
    }

    @Override
    public List<Avis> avis(String orthophonisteId) {
        return base.sql("SELECT * FROM avis WHERE orthophoniste = :o ORDER BY jour DESC, numero DESC")
            .param("o", orthophonisteId).query(AvisEnBase::lire).list();
    }

    @Override
    public Optional<Avis> avisDe(Compte parent, String orthophonisteId) {
        return base.sql("SELECT * FROM avis WHERE orthophoniste = :o AND parent = :p")
            .param("o", orthophonisteId).param("p", parent.identifiant()).query(AvisEnBase::lire).optional();
    }

    @Override
    public synchronized void enregistrer(Compte parent, String orthophonisteId, int note, String commentaire) {
        supprimer(parent, orthophonisteId);
        ajouter(orthophonisteId, parent.identifiant(), note, 0, commentaire, "");
    }

    @Override
    public void supprimer(Compte parent, String orthophonisteId) {
        base.sql("DELETE FROM avis WHERE orthophoniste = :o AND parent = :p")
            .param("o", orthophonisteId).param("p", parent.identifiant()).update();
    }

    @Override
    public void repondre(String orthophonisteId, String avisId, String reponse) {
        base.sql("UPDATE avis SET reponse = :r WHERE orthophoniste = :o AND id = :id")
            .param("r", reponse).param("o", orthophonisteId).param("id", avisId).update();
    }

    private static Avis lire(ResultSet r, int ligne) throws SQLException {
        return new Avis(r.getString("id"), r.getInt("note"), r.getString("commentaire"),
            r.getDate("jour").toLocalDate(), r.getString("reponse"));
    }
}
