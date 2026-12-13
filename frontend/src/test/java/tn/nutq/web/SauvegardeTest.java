package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import tn.nutq.web.bouche.AccordsVideo;
import tn.nutq.web.compte.OrthophonistesEnBase;
import tn.nutq.web.demo.PatientDemo;
import tn.nutq.web.demo.ProgrammeDemo;
import tn.nutq.web.demo.ProgressionDemo;
import tn.nutq.web.demo.SuiviDemo;
import tn.nutq.web.jeu.Badge;
import tn.nutq.web.model.BilanParent;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.DetailMot;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.model.InfosParents;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.Programme;
import tn.nutq.web.moteur.EssaisAnalyses;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.sauvegarde.SeancesEnCours;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tout ce que le site garde (enfants, séances, étoiles, mots choisis, accords vidéo, essais analysés) est dans la base.
 * « Redémarrer » ici : créer de nouveaux services qui ne lisent que la base, et comparer.
 */
// nutq.test.sauvegarde : un contexte à part, avec sa propre base
@SpringBootTest(properties = {"nutq.test.sauvegarde=true",
    "nutq.demo.parent.identifiant=parent", "nutq.demo.parent2.identifiant=parent2",
    "nutq.demo.orthophoniste.identifiant=orthophoniste", "nutq.demo.orthophoniste2.identifiant=orthophoniste2"})
class SauvegardeTest {

    private static final Compte PARENT = new Compte("parent", "Parent", Compte.Role.PARENT);
    private static final Compte ORTHO = new Compte("orthophoniste", "Dr. Amel Ben Ali", Compte.Role.ORTHOPHONISTE);

    @Autowired
    private PatientDemo patients;
    @Autowired
    private SuiviDemo suivi;
    @Autowired
    private ProgressionDemo progressions;
    @Autowired
    private ProgrammeDemo programmes;
    @Autowired
    private AccordsVideo accords;
    @Autowired
    private EssaisAnalyses essais;
    @Autowired
    private SeancesEnCours enCours;
    @Autowired
    private ObjectProvider<Sauvegardes> sauvegardes;
    @Autowired
    private ObjectProvider<OrthophonistesEnBase> fiches;
    @Autowired
    private JdbcClient base;

    @Test
    void unRedemarrageNePerdRien() {
        // Enfants : inscrit par le parent, ajouté par l'orthophoniste (en attente de son parent)
        Patient zoe = patients.inscrire(PARENT, new Inscription("Zoé", "Ben Salah", LocalDate.now().minusYears(8), "o1"));
        Patient sami = patients.ajouter(ORTHO, new Inscription("Sami", "Trabelsi", LocalDate.now().minusYears(9), ""));
        String code = patients.codeParent(sami.id()).orElseThrow();

        // Séance, vérification de l'orthophoniste, messages et observations pour les parents
        FeedbackSeance seance = new FeedbackSeance("s-1", LocalDateTime.now().withNano(0), "fr", "ch",
            List.of(new FeedbackSeance.Ligne("chat", 2, true, List.of("chat"), List.of("ch → s"))), false);
        suivi.envoyerFeedback(zoe.id(), seance);
        suivi.enregistrerVerification(zoe.id(), new FeedbackSeance("s-1", seance.date(), "fr", "ch", seance.lignes(), true));
        suivi.modifierInfosParents(zoe.id(), new InfosParents("Lundi • 17h", "Bravo Zoé"));
        suivi.ajouterBilanParent(zoe.id(), new BilanParent("Son « ch »", "En progrès", "en-progres", "Explication", "Conseil"));

        // Étoiles, mots choisis par l'orthophoniste, accord vidéo, essai analysé par le moteur
        progressions.ajouter(zoe.id(), 7, 2, List.of(Badge.PREMIERE_SEANCE));
        Programme mots = LecteurProgramme.lire("fr", "ch", "cha/peau\nLe chat dort");
        programmes.enregistrer(zoe.id(), mots);
        accords.donner(zoe.id());
        DetailMot detail = new DetailMot("chat", "erreur", false, List.of("ʃ", "a"), List.of("s", "a"),
            List.of(new DetailMot.Faute("ʃ", "ch", "s", "s", "substitution", "ch → s", 0, "message")));
        essais.ajouter(zoe.id(), new EssaisAnalyses.Essai("s-1", seance.date(), "fr", 1, List.of(detail)));

        enCours.noter(zoe.id(), seance);

        // « Redémarrage » : de nouveaux services, qui ne lisent que la base
        PatientDemo patients2 = new PatientDemo(fiches, sauvegardes);
        SuiviDemo suivi2 = new SuiviDemo(sauvegardes);
        ProgressionDemo progressions2 = new ProgressionDemo(sauvegardes);
        ProgrammeDemo programmes2 = new ProgrammeDemo(sauvegardes);
        AccordsVideo accords2 = new AccordsVideo(sauvegardes);
        EssaisAnalyses essais2 = new EssaisAnalyses(sauvegardes);

        assertEquals(patients.patientsDe(PARENT), patients2.patientsDe(PARENT));
        assertEquals(patients.patientsDe(ORTHO), patients2.patientsDe(ORTHO));
        assertEquals(zoe, patients2.parIdentifiant(zoe.identifiant()).orElseThrow());
        assertEquals(code, patients2.codeParent(sami.id()).orElseThrow());
        // Les numéros continuent : pas deux enfants avec le même numéro après un redémarrage
        Patient suivant = patients2.inscrire(PARENT, new Inscription("Ali", "Ben Salah", LocalDate.now().minusYears(7), ""));
        assertEquals("p" + (Integer.parseInt(sami.id().substring(1)) + 1), suivant.id());

        assertEquals(suivi.feedbacks(zoe.id()), suivi2.feedbacks(zoe.id()));
        assertTrue(suivi2.feedbacks(zoe.id()).get(0).verifiee());
        assertEquals(suivi.nonLus(zoe.id()), suivi2.nonLus(zoe.id()));
        assertEquals(new InfosParents("Lundi • 17h", "Bravo Zoé"), suivi2.infosParents(zoe.id()));
        assertEquals(suivi.bilansParents(zoe.id()), suivi2.bilansParents(zoe.id()));
        assertEquals(3, suivi2.feedbacks("p2").size()); // les séances inventées de Lina sont toujours là

        assertEquals(progressions.progression(zoe.id()), progressions2.progression(zoe.id()));
        assertEquals(mots, programmes2.programme(zoe.id(), "fr"));
        assertTrue(accords2.donne(zoe.id()));
        assertEquals(accords.date(zoe.id()), accords2.date(zoe.id()));
        assertEquals(essais.essais(zoe.id()), essais2.essais(zoe.id()));

        assertEquals(List.of(seance), new SeancesEnCours(sauvegardes).de(zoe.id()));
        enCours.retirer(zoe.id(), "fr");
        assertTrue(new SeancesEnCours(sauvegardes).de(zoe.id()).isEmpty());

        // Le parent retire son accord : retiré aussi après un redémarrage
        accords.retirer(zoe.id());
        assertFalse(new AccordsVideo(sauvegardes).donne(zoe.id()));
    }

    @Test
    void uneSauvegardeIllisibleOuInterditeEstIgnoree() {
        Sauvegardes s = sauvegardes.getObject();
        // Des octets qui ne sont pas un état : les séances inventées reviennent
        base.sql("MERGE INTO sauvegarde (cle, donnees, modifie_le) KEY (cle) VALUES ('suivi', :d, CURRENT_TIMESTAMP)")
            .param("d", new byte[]{1, 2, 3}).update();
        assertEquals(3, new SuiviDemo(sauvegardes).feedbacks("p2").size());

        // Une classe hors du site (ici java.net.URI) n'est jamais relue
        Map<String, Object> intrus = new HashMap<>();
        intrus.put("p2", URI.create("https://exemple.tn"));
        s.ecrire("progressions", new HashMap<>(intrus));
        assertTrue(s.lire("progressions", HashMap.class).isEmpty());
        assertEquals(25, new ProgressionDemo(sauvegardes).progression("p2").etoiles());
    }
}
