package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.annotation.DirtiesContext;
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
import tn.nutq.web.model.PaiementPlus;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.Programme;
import tn.nutq.web.moteur.EssaisAnalyses;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.sauvegarde.SeancesEnCours;
import tn.nutq.web.service.TarifPlus;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    private Environment environnement;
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
    @Autowired
    private TarifPlus tarif;

    @Test
    @DirtiesContext
    void lesCodesDeDemonstrationSontRemplacesHorsDemonstration() {
        Patient avant = patients.parIdentifiant("youssef-2741").orElseThrow();
        MockEnvironment environnementPublic = new MockEnvironment().withProperty("server.address", "0.0.0.0")
            .withProperty("nutq.demo.comptes-actifs", "true");
        PatientDemo securise = new PatientDemo(fiches, sauvegardes, tarif, environnementPublic);
        assertTrue(securise.parIdentifiant(avant.identifiant()).isEmpty());
        Patient renouvele = securise.trouver(PARENT, avant.id()).orElseThrow();
        assertEquals(avant.prenom(), renouvele.prenom());
        assertEquals(avant.orthophoniste(), renouvele.orthophoniste());
        assertTrue(renouvele.identifiant().matches("[A-Z2-9]{4}(-[A-Z2-9]{4}){2}"));
        PatientDemo relu = new PatientDemo(fiches, sauvegardes, tarif, environnementPublic);
        assertEquals(renouvele, relu.parIdentifiant(renouvele.identifiant()).orElseThrow());
    }

    @Test
    void lesPaiementsConfirmesGardentLeurMontantEtLeurOrigine() {
        // Un prix au demi-millime de commission permet aussi de vérifier l'arrondi.
        PatientDemo service = new PatientDemo(fiches, sauvegardes, new TarifPlus("12.350"), environnement);
        LocalDate naissance = LocalDate.of(2017, 5, 18);
        Compte parent = new Compte("parent-test-paiement", "Parent", Compte.Role.PARENT);
        int nombreInitial = service.paiementsDe(ORTHO).size();
        Patient invite = service.ajouter(ORTHO, new Inscription("Hanen", "Test", naissance, "o1"));
        String code = service.codeParent(invite.id()).orElseThrow();
        assertNull(service.previsualiserInvitation(parent, code, naissance).originePlus());
        assertEquals(nombreInitial, service.paiementsDe(ORTHO).size());

        Patient active = service.rejoindre(parent, code, naissance);
        assertEquals(Patient.OriginePlus.CABINET, active.originePlus());
        assertThrows(IllegalArgumentException.class, () -> service.rejoindre(parent, code, naissance));
        Patient gratuit = service.inscrire(parent, new Inscription("Lamia", "Test", naissance, ""));
        assertNull(gratuit.originePlus());
        Patient suivi = service.choisirOrthophoniste(parent, gratuit.id(), "o1");
        assertEquals(Patient.OriginePlus.PLATEFORME, suivi.originePlus());
        assertThrows(IllegalArgumentException.class, () -> service.choisirOrthophoniste(parent, gratuit.id(), "o1"));

        PatientDemo relu = new PatientDemo(fiches, sauvegardes, new TarifPlus("99"), environnement);
        List<PaiementPlus> historique = relu.paiementsDe(ORTHO);
        assertEquals(nombreInitial + 2, historique.size());
        assertEquals(suivi.id(), historique.get(0).patientId());
        assertEquals(60, historique.get(0).taux());
        assertEquals(7410, historique.get(0).gainMillimes());
        PaiementPlus cabinet = historique.get(1);
        assertEquals(85, cabinet.taux());
        assertEquals(12350, cabinet.montantMillimes());
        assertEquals(10498, cabinet.gainMillimes());
        assertEquals(1852, cabinet.partNutqMillimes());
        assertEquals(service.paiementsDe(ORTHO), historique);
        assertTrue(relu.paiementsDe(parent).isEmpty());
        assertNull(relu.parIdentifiant("youssef-2741").orElseThrow().originePlus());
    }

    @Test
    void lesTroisActivationsSansTarifConserventLeurOrigineSansGenererDePaiement() {
        LocalDate naissance = LocalDate.of(2018, 9, 17);
        Compte parent = new Compte("parent-test-sans-tarif", "Parent", Compte.Role.PARENT);
        PatientDemo avant = new PatientDemo(fiches, sauvegardes, new TarifPlus("9.500"), environnement);
        Patient dejaPaye = avant.inscrire(parent, new Inscription("Amina", "Test", naissance, "o1"));
        List<PaiementPlus> historique = avant.paiementsDe(ORTHO);
        assertEquals(dejaPaye.id(), historique.get(0).patientId());

        PatientDemo service = new PatientDemo(fiches, sauvegardes, new TarifPlus(""), environnement);
        Patient invite = service.ajouter(ORTHO, new Inscription("Lina", "Test", naissance, "o1"));
        String code = service.codeParent(invite.id()).orElseThrow();
        Patient avecCode = service.rejoindre(parent, code, naissance);
        Patient direct = service.inscrire(parent, new Inscription("Imen", "Test", naissance, "o1"));
        Patient gratuit = service.inscrire(parent, new Inscription("Omar", "Test", naissance, ""));
        Patient surclasse = service.choisirOrthophoniste(parent, gratuit.id(), "o1");

        assertEquals(Patient.OriginePlus.CABINET, avecCode.originePlus());
        assertEquals(Patient.OriginePlus.PLATEFORME, direct.originePlus());
        assertEquals(Patient.OriginePlus.PLATEFORME, surclasse.originePlus());
        assertThrows(IllegalArgumentException.class, () -> service.rejoindre(parent, code, naissance));
        assertThrows(IllegalArgumentException.class, () -> service.choisirOrthophoniste(parent, gratuit.id(), "o1"));

        PatientDemo relu = new PatientDemo(fiches, sauvegardes, new TarifPlus("18"), environnement);
        assertTrue(relu.patientsDe(parent).containsAll(List.of(avecCode, direct, surclasse)));
        assertTrue(relu.patientsDe(ORTHO).containsAll(List.of(avecCode, direct, surclasse)));
        assertEquals(historique, relu.paiementsDe(ORTHO));
    }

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
        PatientDemo patients2 = new PatientDemo(fiches, sauvegardes, tarif, environnement);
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
