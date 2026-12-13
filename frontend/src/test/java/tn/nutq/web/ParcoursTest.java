package tn.nutq.web;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.nutq.web.jeu.Badge;
import tn.nutq.web.jeu.Coffre;
import tn.nutq.web.jeu.Niveau;
import tn.nutq.web.model.Avancement;
import tn.nutq.web.model.Avis;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.ProfilOrthophoniste;
import tn.nutq.web.model.Reputation;
import tn.nutq.web.model.Seance;
import tn.nutq.web.saisie.LecteurInscription;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.service.AvisService;
import tn.nutq.web.service.PatientService;
import tn.nutq.web.service.ProgrammeService;
import tn.nutq.web.service.ProgressionService;
import tn.nutq.web.service.PropositionService;
import tn.nutq.web.service.SuiviService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Identifiants fixés ici : changer ceux d'application.properties ne casse pas les tests
@SpringBootTest(properties = {
    "nutq.demo.parent.identifiant=parent", "nutq.demo.parent2.identifiant=parent2",
    "nutq.demo.orthophoniste.identifiant=orthophoniste", "nutq.demo.orthophoniste2.identifiant=orthophoniste2"})
@AutoConfigureMockMvc
class ParcoursTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private SuiviService suivi;
    @Autowired
    private ProgrammeService programmes;
    @Autowired
    private PropositionService propositions;
    @Autowired
    private ProgressionService progressions;
    @Autowired
    private PatientService patients;
    @Autowired
    private AvisService avis;

    @Value("${nutq.demo.parent.mot-de-passe}")
    private String motDePasseParent;
    @Value("${nutq.demo.parent2.mot-de-passe}")
    private String motDePasseParent2;
    @Value("${nutq.demo.orthophoniste.mot-de-passe}")
    private String motDePasseOrtho;

    // Patients de PatientDemo
    private static final String YOUSSEF = "p1";
    private static final String LINA = "p2";
    private static final String NOUR = "p4"; // suivi par un autre orthophoniste

    private MockHttpSession session = new MockHttpSession();

    @BeforeEach
    void youssefEntre() throws Exception {
        entrer("youssef-2741").andExpect(redirectedUrl("/enfant"));
    }

    @Test
    void toutesLesPagesPartagentLEntete() throws Exception {
        for (String url : new String[]{"/", "/enfant/entree", "/enfant", "/exercice", "/connexion", "/inscription"}) {
            mvc.perform(get(url).session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"entete-nutq\"")));
        }
    }

    @Test
    void uneLectureDunAncienOngletNeNotePasLaNouvelleSeance() throws Exception {
        demarrer("fr");
        var page = mvc.perform(get("/exercice").session(session)).andReturn().getModelAndView();
        Seance francaise = (Seance) page.getModel().get("seance");
        mvc.perform(multipart("/api/analyser-audio").file(new MockMultipartFile("audio", new byte[]{1}))
                .param("etape", "1").param("seance", francaise.getId()).session(session))
            .andExpect(status().isOk());

        demarrer("ar");
        page = mvc.perform(get("/exercice").session(session)).andReturn().getModelAndView();
        Seance arabe = (Seance) page.getModel().get("seance");
        mvc.perform(multipart("/api/analyser-audio").file(new MockMultipartFile("audio", new byte[]{1}))
                .param("etape", "1").param("seance", francaise.getId()).session(session))
            .andExpect(status().isConflict());
        mvc.perform(post("/exercice/suite").param("etape", "1").param("seance", francaise.getId()).session(session))
            .andExpect(redirectedUrl("/enfant"));
        assertFalse(arabe.isCommencee());
    }

    @Test
    void leBilanRefleteLesMotsReellementReussis() throws Exception {
        demarrer("fr");
        analyser(1).andExpect(jsonPath("$.erreurDetectee").value(true));
        mvc.perform(get("/bilan").session(session)).andExpect(redirectedUrl("/enfant")); // séance pas encore terminée
        terminer();
        mvc.perform(get("/bilan").session(session))
            .andExpect(content().string(containsString(">chaussure<")))
            .andExpect(content().string(not(containsString(">chat<"))));
    }

    @Test
    void leParcoursArabeAfficheUnePhraseDeDroiteAGauche() throws Exception {
        demarrer("ar");
        mvc.perform(get("/exercice").param("etape", "2").session(session))
            .andExpect(content().string(containsString("dir=\"rtl\"")))
            .andExpect(content().string(containsString("data-mot=\"شَرِبَ\"")));
        analyser(2).andExpect(jsonPath("$.motsStatuts.length()").value(3));
    }

    @Test
    void lesCasLimitesSontGeres() throws Exception {
        mvc.perform(get("/bilan").session(session)).andExpect(redirectedUrl("/enfant"));
        mvc.perform(get("/exercice").param("etape", "99").session(session))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("data-etape=\"3\"")));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD) // aucune séance commencée par un autre test
    void lOrthophonisteVoitUnExerciceAvantLaFinDeLaSeance() throws Exception {
        String fiche = "/orthophoniste/patients/" + YOUSSEF;
        int avant = suivi.feedbacks(YOUSSEF).size();
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get(fiche).session(session)).andExpect(content().string(not(containsString("En cours"))));

        entrer("youssef-2741");
        demarrer("fr");
        analyser(1);
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste").session(session)).andExpect(content().string(containsString("1 exercice lu sur 3")));
        mvc.perform(get(fiche).session(session)).andExpect(content().string(containsString("En cours")))
            .andExpect(content().string(containsString("1 exercice lu sur 3")));
        assertEquals(avant, suivi.feedbacks(YOUSSEF).size()); // pas encore dans les progrès

        // À la fin, le feedback remplace la séance en cours
        entrer("youssef-2741");
        demarrer("fr");
        analyser(1);
        terminer();
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get(fiche).session(session)).andExpect(content().string(not(containsString("En cours"))))
            .andExpect(content().string(containsString("1 nouveau")));
        assertEquals(avant + 1, suivi.feedbacks(YOUSSEF).size());
    }

    @Test
    void lOrthophonisteRecoitUnSeulFeedbackParSeance() throws Exception {
        suivi.marquerLus(YOUSSEF);
        int avant = suivi.feedbacks(YOUSSEF).size();
        demarrer("fr");
        analyser(1);
        assertEquals(avant, suivi.feedbacks(YOUSSEF).size()); // rien avant la fin de la séance
        terminer();
        terminer();
        assertEquals(avant + 1, suivi.feedbacks(YOUSSEF).size());
        assertEquals(List.of("chat"), suivi.feedbacks(YOUSSEF).get(0).lignes().get(0).motsARevoir());
        assertEquals(0, suivi.feedbacks(YOUSSEF).get(0).lignes().get(1).essais());

        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste/patients/" + YOUSSEF).session(session))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Le chat cherche sa chaussure")))
            .andExpect(content().string(containsString("1 nouveau")));
    }

    @Test
    @DirtiesContext
    void lOrthophonisteChoisitLesMotsDeLaProchaineSeance() throws Exception {
        demarrer("fr");
        analyser(1);
        connecter("orthophoniste", motDePasseOrtho);
        donner("r", "rou/g(e)\r\n\r\nLe ra(t) rit");
        entrer("youssef-2741"); // reprendre le jeu après la rotation de la session adulte
        mvc.perform(get("/exercice").session(session)) // la séance en cours ne change pas
            .andExpect(content().string(containsString("data-mot=\"chat\"")));

        demarrer("fr");
        mvc.perform(get("/exercice").session(session))
            .andExpect(content().string(containsString("data-mot=\"rouge\"")))
            .andExpect(content().string(not(containsString("schema-bouche-box"))));
        analyser(2).andExpect(jsonPath("$.motsStatuts.length()").value(3));

        connecter("orthophoniste", motDePasseOrtho); // l'espace enfant l'avait déconnecté

        // Saisie refusée : message affiché, programme conservé
        donner("r", "rou//ge").andExpect(flash().attributeExists("programmeErreur"));
        assertEquals(2, programmes.programme(YOUSSEF, "fr").total());
    }

    @Test
    void toutesLesPropositionsPeuventEtreDonneesALEnfant() {
        Map<String, List<String>> sons = Map.of("fr", List.of("ch", "s", "r"), "ar", List.of("ش", "س"));
        sons.forEach((langue, liste) -> liste.forEach(son -> List.of("mots", "phrases").forEach(type -> {
            List<String> lignes = propositions.proposer(langue, son, type);
            assertFalse(lignes.isEmpty(), langue + " " + son + " " + type);
            LecteurProgramme.lire(langue, son, String.join("\n", lignes)); // lève une exception si illisible
        })));
    }

    @Test
    @DirtiesContext
    void lesEtoilesNeBaissentJamaisEtSontCompteesUneFois() throws Exception {
        demarrer("fr");
        analyser(1).andExpect(jsonPath("$.etoiles").value(2)); // « chat » à revoir
        analyser(1).andExpect(jsonPath("$.etoiles").value(3));
        analyser(2).andExpect(jsonPath("$.etoilesSeance").value(6));
        assertEquals(0, progressions.progression(YOUSSEF).etoiles()); // ajoutées en fin de séance

        terminer();
        terminer();
        assertEquals(6, progressions.progression(YOUSSEF).etoiles());
        assertEquals(20, progressions.progression(YOUSSEF).coupes()); // 6 étoiles sur 9
        assertEquals(Niveau.POUSSE, progressions.progression(YOUSSEF).getNiveau());
        assertEquals(Set.of(Badge.PREMIERE_SEANCE, Badge.PERSEVERANT), progressions.progression(YOUSSEF).badges());
        mvc.perform(get("/bilan").session(session))
            .andExpect(content().string(containsString("Nouveau niveau")))
            .andExpect(content().string(containsString("Persévérant")));
        mvc.perform(get("/enfant").session(session))
            .andExpect(content().string(containsString("6 étoiles")))
            .andExpect(content().string(containsString("Rejouer")));
    }

    @Test
    void laCarteMeneDuDepartAuCoffre() throws Exception {
        demarrer("fr");
        mvc.perform(get("/enfant").session(session))
            .andExpect(content().string(containsString("Jouer l&#39;étape 1")))
            .andExpect(content().string(containsString("Étape 2, pas encore ouverte")));
        analyser(1);
        continuer(1).andExpect(redirectedUrl("/enfant?avance"));
        mvc.perform(get("/enfant").session(session))
            .andExpect(content().string(containsString("Étape 1, 2 étoiles sur 3")))
            .andExpect(content().string(containsString("Jouer l&#39;étape 2")));

        // Sans micro, on peut passer un exercice : l'enfant n'est jamais bloqué
        continuer(2).andExpect(redirectedUrl("/enfant?avance"));
        analyser(3);
        mvc.perform(get("/enfant").session(session)).andExpect(content().string(containsString("Ouvrir le coffre")));
        continuer(3).andExpect(redirectedUrl("/bilan"));
        mvc.perform(get("/exercice").session(session)).andExpect(redirectedUrl("/enfant")); // séance terminée
    }

    @Test
    void leCoffreDependDeLaPerformance() {
        assertEquals(Coffre.OR, Coffre.pour(9, 9));
        assertEquals(30, Coffre.coupes(9, 9));
        assertEquals(30, Coffre.coupes(24, 24)); // même gain pour une séance plus longue
        assertEquals(Coffre.ARGENT, Coffre.pour(6, 9));
        assertEquals(Coffre.BOIS, Coffre.pour(5, 9));
        assertEquals(Coffre.BOIS, Coffre.pour(0, 9));
        assertEquals(5, Coffre.coupes(0, 9)); // jamais vide
    }

    @Test
    void chaqueLangueGardeSaSeance() throws Exception {
        demarrer("fr");
        analyser(1);
        continuer(1);
        mvc.perform(get("/enfant").param("langue", "ar").session(session))
            .andExpect(content().string(containsString("Jouer l&#39;étape 1")));
        mvc.perform(get("/enfant").param("langue", "fr").session(session))
            .andExpect(content().string(containsString("Jouer l&#39;étape 2")));
    }

    @Test
    @DirtiesContext
    void chaquePatientASesMotsEtSonSuivi() throws Exception {
        connecter("orthophoniste", motDePasseOrtho);
        donner("r", "rou/g(e)");
        assertEquals("r", programmes.programme(YOUSSEF, "fr").son());
        assertEquals("ch", programmes.programme(NOUR, "fr").son());
        int deLina = suivi.feedbacks(LINA).size();

        // Deux enfants jouent à tour de rôle : chacun retrouve sa séance
        entrer("youssef-2741");
        analyser(1);
        Seance partieYoussef = (Seance) mvc.perform(get("/exercice").session(session)).andReturn()
            .getModelAndView().getModel().get("seance");
        mvc.perform(post("/enfant/sortie").session(session));
        mvc.perform(get("/enfant").session(session)).andExpect(redirectedUrl("/enfant/entree"));
        entrer("nour-6475");
        var pageNour = mvc.perform(get("/exercice").session(session))
            .andExpect(content().string(containsString("data-mot=\"chat\"")))
            .andExpect(content().string(not(containsString(partieYoussef.getId())))).andReturn();
        Seance partieNour = (Seance) pageNour.getModelAndView().getModel().get("seance");
        assertFalse(partieNour.isCommencee());
        entrer("youssef-2741");
        mvc.perform(get("/enfant").session(session)).andExpect(content().string(containsString("Étape 1, 1 étoiles sur 3")));
        mvc.perform(get("/exercice").session(session)).andExpect(model().attribute("seance", partieYoussef));

        terminer();
        assertEquals(1, suivi.feedbacks(YOUSSEF).size());
        assertEquals(deLina, suivi.feedbacks(LINA).size());
        assertEquals(0, suivi.feedbacks(NOUR).size());
    }

    @Test
    void chacunNeVoitQueSesPatients() throws Exception {
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste").session(session))
            .andExpect(content().string(containsString("Youssef")))
            .andExpect(content().string(containsString("Lina")))
            .andExpect(content().string(not(containsString("Nour"))));
        mvc.perform(get("/orthophoniste/patients/" + NOUR).session(session)).andExpect(status().isNotFound());
        for (String action : new String[]{"suivi", "programme", "feedbacks-lus"}) {
            mvc.perform(post("/orthophoniste/patients/" + NOUR + "/" + action).session(session)
                    .param("prochaineSeance", "x").param("messageParents", "x")
                    .param("langue", "fr").param("son", "x").param("exercices", "x"))
                .andExpect(status().isNotFound());
        }
        assertEquals("ch", programmes.programme(NOUR, "fr").son());

        connecter("parent", motDePasseParent);
        mvc.perform(get("/parents").session(session)).andExpect(content().string(containsString("Suivi de")));
        mvc.perform(get("/parents").param("enfant", LINA).session(session)).andExpect(status().isNotFound());
        mvc.perform(post("/parents/jouer").param("enfant", LINA).session(session)).andExpect(status().isNotFound());
        mvc.perform(post("/parents/jouer").param("enfant", YOUSSEF).session(session)).andExpect(redirectedUrl("/enfant"));
    }

    @Test
    void lAppareilSeSouvientDeLEnfant() throws Exception {
        Cookie cookie = entrer("lina-5308").andReturn().getResponse().getCookie("nutq-joueur");
        assertTrue(cookie.isHttpOnly());
        assertTrue(cookie.getValue().matches("[a-zA-Z0-9_-]{43}"));

        // Navigateur rouvert : nouvelle session, même cookie
        mvc.perform(get("/").cookie(cookie))
            .andExpect(content().string(containsString("Continuer avec")))
            .andExpect(content().string(containsString("Lina")));
        mvc.perform(get("/enfant").cookie(cookie)).andExpect(status().isOk())
            .andExpect(content().string(containsString("Lina")));
        mvc.perform(get("/enfant").cookie(new Cookie("nutq-joueur", "inconnu"))).andExpect(redirectedUrl("/enfant/entree"));

        Cookie efface = mvc.perform(post("/enfant/sortie").cookie(cookie).session(session))
            .andExpect(redirectedUrl("/enfant/entree")).andReturn().getResponse().getCookie("nutq-joueur");
        assertEquals(0, efface.getMaxAge());
        mvc.perform(get("/enfant").cookie(cookie)).andExpect(redirectedUrl("/enfant/entree"));
        mvc.perform(get("/").session(session)).andExpect(content().string(not(containsString("Continuer avec"))));
    }

    @Test
    void lEspaceAdulteSeFermeQuandLEnfantJoue() throws Exception {
        connecter("parent", motDePasseParent);
        mvc.perform(post("/parents/jouer").param("enfant", YOUSSEF).session(session)).andExpect(redirectedUrl("/enfant"));
        mvc.perform(get("/enfant").session(session)).andExpect(status().isOk());
        mvc.perform(get("/parents").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));
    }

    @Test
    void sansIdentifiantLEspaceEnfantResteFerme() throws Exception {
        for (String url : new String[]{"/enfant", "/exercice", "/bilan"}) {
            mvc.perform(get(url)).andExpect(redirectedUrl("/enfant/entree"));
        }
        mvc.perform(multipart("/api/analyser-audio").file(new MockMultipartFile("audio", new byte[]{1})))
            .andExpect(status().isForbidden());
        entrer("inconnu-0000").andExpect(redirectedUrl("/enfant/entree"));
    }

    @Test
    @DirtiesContext
    void unParentInscritSonEnfantQuiPeutJouer() throws Exception {
        // Après la connexion, on revient au formulaire demandé
        mvc.perform(get("/parents/inscription").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));
        connecter("parent", motDePasseParent).andExpect(redirectedUrl("/parents/inscription"));

        String septAns = LocalDate.now().minusYears(7).toString();
        String demain = LocalDate.now().plusDays(1).toString();
        inscrire("", septAns, "o2", true).andExpect(content().string(containsString("Vérifiez le prénom")));
        inscrire("<b>", septAns, "o2", true).andExpect(content().string(containsString("Vérifiez le prénom")));
        inscrire("Zoé", demain, "o2", true).andExpect(content().string(containsString("Vérifiez la date")))
            .andExpect(content().string(containsString("value=\"Zoé\""))); // la saisie est gardée
        // De 6 ans le jour même à la veille des 13 ans
        LocalDate jour = LocalDate.now();
        for (LocalDate horsLimite : List.of(jour.minusDays(1), jour.minusYears(6).plusDays(1), jour.minusYears(13))) {
            inscrire("Zoé", horsLimite.toString(), "o2", true).andExpect(content().string(containsString("de 6 à 12 ans.</p>")));
        }
        for (LocalDate limite : List.of(jour.minusYears(6), jour.minusYears(13).plusDays(1))) {
            assertEquals(limite, LecteurInscription.lireEnfant("Zoé", "Ben Salah", limite.toString(), "").naissance());
        }
        inscrire("Zoé", "n'importe quoi", "o2", true).andExpect(content().string(containsString("Vérifiez la date")));
        inscrire("Zoé", septAns, "o9", true).andExpect(content().string(containsString("Choisissez l&#39;orthophoniste")));
        inscrire("Zoé", septAns, "o2", false).andExpect(content().string(containsString("Votre accord")));
        Compte parent = new Compte("parent", "", Compte.Role.PARENT);
        assertEquals(1, patients.patientsDe(parent).size()); // aucun enregistrement après une erreur

        inscrire("Zoé", septAns, "o2", true).andExpect(status().is3xxRedirection());
        inscrire("Zoé", septAns, "o2", true).andExpect(content().string(containsString("déjà inscrit")));
        inscrire("سَارَة", septAns, "o1", true).andExpect(status().is3xxRedirection());
        List<Patient> enfants = patients.patientsDe(parent);
        assertEquals(3, enfants.size());
        Patient zoe = enfants.get(1);
        assertTrue(zoe.identifiant().matches("[A-Z2-9]{4}(-[A-Z2-9]{4}){2}"), zoe.identifiant());
        assertTrue(enfants.get(2).identifiant().matches("[A-Z2-9]{4}(-[A-Z2-9]{4}){2}"));

        // Reliée au bon orthophoniste seulement, et elle entre avec son identifiant, même en majuscules
        assertTrue(patients.trouver(new Compte("orthophoniste2", "", Compte.Role.ORTHOPHONISTE), zoe.id()).isPresent());
        assertFalse(patients.trouver(new Compte("orthophoniste", "", Compte.Role.ORTHOPHONISTE), zoe.id()).isPresent());
        entrer(" " + zoe.identifiant().toUpperCase() + " ").andExpect(redirectedUrl("/enfant"));
        mvc.perform(get("/enfant").session(session)).andExpect(content().string(containsString("Zoé")));
    }

    @Test
    @DirtiesContext
    void unParentCreeSonCompte() throws Exception {
        String motDePasse = "nuage forêt cuivre tulipe";
        creerCompte("", "sami", motDePasse).andExpect(content().string(containsString("Vérifiez votre nom")));
        creerCompte("Sami", "sa mi", motDePasse).andExpect(content().string(containsString("sans espace")));
        creerCompte("Sami", "sami", "court").andExpect(content().string(containsString("entre 15 et 128")));
        creerCompte("Sami", "Orthophoniste", motDePasse)
            .andExpect(content().string(containsString("déjà pris")))
            .andExpect(content().string(not(containsString(motDePasse)))); // jamais renvoyé dans la page
        mvc.perform(get("/parents").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));

        // Connecté tout de suite, sans aucun enfant ni accès à l'espace orthophoniste
        creerCompte("Sami Ben Salah", "sami@exemple.tn", motDePasse).andExpect(redirectedUrl("/parents/inscription"));
        mvc.perform(get("/parents").session(session))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Sami Ben Salah")))
            .andExpect(content().string(containsString("Aucun enfant")))
            .andExpect(content().string(not(containsString("Consentement actif"))));
        mvc.perform(get("/orthophoniste").session(session)).andExpect(redirectedUrl("/connexion?espace=orthophoniste"));

        mvc.perform(post("/deconnexion").session(session));
        session = new MockHttpSession();
        creerCompte("Autre", "SAMI@exemple.tn", motDePasse).andExpect(content().string(containsString("déjà pris")));
        connecter("sami@exemple.tn", motDePasse);
        mvc.perform(get("/parents").session(session)).andExpect(status().isOk());
    }

    private ResultActions creerCompte(String nom, String identifiant, String motDePasse) throws Exception {
        return mvc.perform(post("/inscription").session(session)
            .param("nom", nom).param("identifiant", identifiant).param("motDePasse", motDePasse));
    }

    private ResultActions inscrire(String prenom, String naissance, String orthophoniste, boolean accord) throws Exception {
        ResultActions etape1 = mvc.perform(post("/parents/inscription").session(session).param("prenom", prenom)
            .param("nom", "Ben Salah").param("naissance", naissance));
        if (etape1.andReturn().getResponse().getStatus() == 200) {
            return etape1; // erreur de saisie
        }
        etape1.andExpect(redirectedUrl("/parents/inscription/formule"));
        return mvc.perform(post("/parents/inscription/orthophoniste").session(session)
            .param("orthophoniste", orthophoniste).param("accord", String.valueOf(accord)));
    }

    @Test
    @DirtiesContext
    void lOrthophonisteCorrigeLIA() throws Exception {
        String id = suivi.feedbacks(LINA).get(0).id();
        String adresse = "/orthophoniste/patients/" + LINA + "/seances/" + id;
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get(adresse).session(session)).andExpect(status().isOk())
            .andExpect(content().string(containsString("La roue tourne")));

        // « roue » (ligne 2, mot 1) était réussi, « rat » (ligne 1, mot 1) est à revoir, le reste est confirmé
        mvc.perform(post(adresse).param("mot-2-1", "reussi").param("mot-1-1", "a-revoir").param("mot-99-0", "a-revoir").session(session))
            .andExpect(redirectedUrl("/orthophoniste/patients/" + LINA + "#feedback"));
        var seance = suivi.feedbacks(LINA).get(0);
        assertTrue(seance.verifiee());
        assertEquals(id, seance.id());
        assertEquals(2, seance.getCorrections());
        assertEquals(List.of("roue"), seance.lignes().get(2).avisIa()); // l'avis de l'IA est conservé
        assertEquals(List.of("rat", "robot"),
            Avancement.de(suivi.feedbacks(LINA)).motsARevoir().stream().map(Avancement.MotARevoir::mot).toList());
        assertEquals(0, suivi.nonLus(LINA));

        // Revenir à l'avis de l'IA annule la correction
        mvc.perform(post(adresse).param("mot-2-1", "a-revoir").param("mot-1-1", "reussi").session(session));
        assertEquals(0, suivi.feedbacks(LINA).get(0).getCorrections());

        connecter("parent2", motDePasseParent2);
        mvc.perform(get("/parents").session(session)).andExpect(content().string(containsString("Vérifié par l'orthophoniste")));

        // Séance inconnue, séance d'un autre patient, patient d'un autre orthophoniste
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste/patients/" + LINA + "/seances/inconnue").session(session)).andExpect(status().isNotFound());
        mvc.perform(post("/orthophoniste/patients/" + YOUSSEF + "/seances/" + id).session(session)).andExpect(status().isNotFound());
        mvc.perform(get("/orthophoniste/patients/" + NOUR + "/seances/" + id).session(session)).andExpect(status().isNotFound());
    }

    @Test
    void unMotReussiDepuisNEstPlusARevoir() {
        // Lina : « rat » et « gros » étaient ratés avant sa dernière séance, plus maintenant
        Avancement avancement = Avancement.de(suivi.feedbacks(LINA));
        assertEquals(List.of("roue", "robot"), avancement.motsARevoir().stream().map(Avancement.MotARevoir::mot).toList());
        assertEquals(8, avancement.recentes().get(0).getMotsReussis());
        assertEquals(10, avancement.recentes().get(0).getMotsLus());
    }

    @Test
    void lesLettresArabesRestentAttacheesEntreLesSyllabes() {
        assertEquals(List.of("تُشْـ", "ـرِ", "قُ"), programmes.programme(YOUSSEF, "ar").exercice(1).get(0).syllabes());
        assertEquals("تُشْرِقُ", programmes.programme(YOUSSEF, "ar").exercice(1).get(0).complet());
    }

    @Test
    @DirtiesContext
    void chaqueEspaceEstReserveAuBonCompte() throws Exception {
        // Mauvais mot de passe, puis compte parent : l'espace orthophoniste reste fermé
        connecter("orthophoniste", "faux").andExpect(redirectedUrl("/connexion?espace=orthophoniste"));
        mvc.perform(get("/parents").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));
        connecter("parent", motDePasseParent).andExpect(redirectedUrl("/parents"));
        mvc.perform(get("/orthophoniste").session(session)).andExpect(redirectedUrl("/connexion?espace=orthophoniste"));
        donner("r", "pirate").andExpect(redirectedUrl("/connexion?espace=orthophoniste"));
        noter("pirate", "pirate");
        mvc.perform(post("/orthophoniste/propositions").param("langue", "fr").param("son", "ch").param("type", "mots").session(session))
            .andExpect(status().isForbidden());
        assertEquals("ch", programmes.programme(YOUSSEF, "fr").son());
        mvc.perform(get("/parents").session(session))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("pirate"))));

        // L'orthophoniste écrit, le parent lit
        connecter("orthophoniste", motDePasseOrtho).andExpect(redirectedUrl("/orthophoniste"));
        noter("Lundi 10h", "Relire <doucement>");
        mvc.perform(get("/parents").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));
        connecter("parent", motDePasseParent);
        mvc.perform(get("/parents").session(session))
            .andExpect(content().string(containsString("Lundi 10h")))
            .andExpect(content().string(containsString("Relire &lt;doucement&gt;")));

        mvc.perform(post("/deconnexion").session(session)).andExpect(redirectedUrl("/"));
        mvc.perform(get("/parents")).andExpect(redirectedUrl("/connexion?espace=parent"));
    }

    @Test
    @DirtiesContext
    void unParentNoteSeulementLOrthophonisteDeSonEnfant() throws Exception {
        String amel = "/parents/orthophonistes/o1";
        String karim = "/parents/orthophonistes/o2";
        mvc.perform(get("/parents/orthophonistes").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));
        connecter("parent", motDePasseParent);
        mvc.perform(get("/parents/orthophonistes").session(session))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Suit votre enfant")));
        mvc.perform(get("/parents/inscription").param("orthophoniste", "o2").session(session))
            .andExpect(content().string(containsString("name=\"orthophoniste\" value=\"o2\"")));
        mvc.perform(get("/parents/orthophonistes/inconnu").session(session)).andExpect(status().isNotFound());

        // L'orthophoniste d'un autre enfant : lecture seule
        mvc.perform(get(karim).session(session))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("name=\"note\""))));
        donnerAvis(karim, "1", "faux").andExpect(status().isNotFound());
        assertEquals(2, avis.avis("o2").size());

        // Note obligatoire, texte limité, puis un seul avis par parent
        int avant = avis.avis("o1").size();
        donnerAvis(amel, "0", "sans note").andExpect(flash().attributeExists("erreur"));
        donnerAvis(amel, "6", "").andExpect(flash().attributeExists("erreur"));
        donnerAvis(amel, "5", "a".repeat(501)).andExpect(flash().attributeExists("erreur"));
        assertEquals(avant, avis.avis("o1").size());
        donnerAvis(amel, "2", "premier");
        donnerAvis(amel, "4", "Très <bien>");
        assertEquals(avant + 1, avis.avis("o1").size());
        String page = mvc.perform(get(amel).session(session))
            .andExpect(content().string(containsString("Très &lt;bien&gt;")))
            .andExpect(content().string(not(containsString("premier"))))
            .andReturn().getResponse().getContentAsString();
        // La barre montre au parent son propre nom, mais les avis restent anonymes
        assertFalse(page.substring(page.indexOf("</header>")).contains("Parent de Youssef"));

        // Une réponse disparaît si le parent change son avis
        String id = avis.avis("o1").get(0).id();
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste").session(session)).andExpect(content().string(containsString("Avis des parents")));
        mvc.perform(post("/orthophoniste/avis/" + id).param("reponse", "Merci beaucoup").session(session))
            .andExpect(redirectedUrl("/orthophoniste/avis"));
        mvc.perform(post("/orthophoniste/avis/" + avis.avis("o2").get(0).id()).param("reponse", "intrus").session(session));
        assertEquals("", avis.avis("o2").get(0).reponse());
        mvc.perform(get("/orthophoniste/avis").session(session)).andExpect(content().string(containsString("Merci beaucoup")));
        connecter("parent", motDePasseParent);
        mvc.perform(get(amel).session(session)).andExpect(content().string(containsString("Merci beaucoup")));
        donnerAvis(amel, "3", "");
        assertEquals("", avis.avis("o1").get(0).reponse());

        mvc.perform(post(amel + "/avis/suppression").session(session));
        assertEquals(avant, avis.avis("o1").size());
    }

    @Test
    void leClassementTientCompteDuNombreDAvis() {
        Reputation unSeul = reputation("seul", 5);
        Reputation plusieurs = reputation("plusieurs", 5, 5, 5, 4);
        Reputation aucun = reputation("aucun");
        Reputation mauvais = reputation("mauvais", 1, 2);
        assertEquals(List.of(plusieurs, unSeul, mauvais, aucun),
            List.of(mauvais, aucun, unSeul, plusieurs).stream().sorted(Reputation.CLASSEMENT).toList());
        assertEquals("4,8", plusieurs.getMoyenneAffichee());
        assertEquals(75, plusieurs.pourcentage(5));
        assertEquals(0, aucun.getMoyenne());
    }

    private static Reputation reputation(String id, int... notes) {
        return new Reputation(new Orthophoniste(id, id, null, false),
            IntStream.of(notes).mapToObj(n -> new Avis("a", n, "", LocalDate.now(), "")).toList());
    }

    private ResultActions donnerAvis(String adresse, String note, String commentaire) throws Exception {
        return mvc.perform(post(adresse + "/avis").param("note", note).param("commentaire", commentaire).session(session));
    }

    @Test
    @DirtiesContext
    void unPatientDuCabinetJoueApresLAccordDeSonParent() throws Exception {
        Compte ortho = new Compte("orthophoniste", "", Compte.Role.ORTHOPHONISTE);
        Compte parent = new Compte("parent", "", Compte.Role.PARENT);
        String naissance = LocalDate.now().minusYears(6).toString();
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste/ajout").session(session)).andExpect(status().isOk());
        ajouter("", naissance).andExpect(content().string(containsString("Vérifiez le prénom")));
        ajouter("Sami", "2099-01-01").andExpect(content().string(containsString("Vérifiez la date")))
            .andExpect(content().string(containsString("value=\"Sami\"")));
        assertEquals(3, patients.patientsDe(ortho).size());

        ajouter("Sami", LocalDate.now().minusYears(5).toString()).andExpect(content().string(containsString("de 6 à 12 ans.</p>")));
        ajouter("Sami", naissance).andExpect(status().is3xxRedirection());
        ajouter("sami", naissance).andExpect(content().string(containsString("déjà dans votre liste")));
        Patient sami = patients.patientsDe(ortho).get(3);
        String fiche = "/orthophoniste/patients/" + sami.id();
        String code = patients.codeParent(sami.id()).orElseThrow();
        assertTrue(code.matches("[2-9A-Z]{4}-[2-9A-Z]{4}"), code);
        mvc.perform(get(fiche + "/invitation").session(session)).andExpect(content().string(containsString(code)));
        mvc.perform(get("/orthophoniste").session(session)).andExpect(content().string(containsString("En attente du parent")));
        mvc.perform(get(fiche).session(session))
            .andExpect(content().string(containsString("Voir le code du parent")))
            .andExpect(content().string(not(containsString(sami.identifiant()))));
        mvc.perform(get("/orthophoniste/patients/" + NOUR + "/invitation").session(session)).andExpect(status().isNotFound());
        mvc.perform(post("/orthophoniste/patients/" + LINA + "/annulation").session(session)); // déjà reliée : rien ne change
        assertEquals(4, patients.patientsDe(ortho).size());

        // Sans l'accord du parent, l'enfant ne joue pas
        assertTrue(patients.parIdentifiant(sami.identifiant()).isEmpty());

        connecter("parent", motDePasseParent);
        mvc.perform(get("/parents/inscription").session(session)).andExpect(content().string(containsString("Utiliser mon code")));
        mvc.perform(get("/parents/code").session(session)).andExpect(status().isOk());
        verifierInvitation("AAAA-AAAA", naissance).andExpect(content().string(containsString("ne correspondent pas")))
            .andExpect(content().string(not(containsString(sami.orthophoniste()))));
        verifierInvitation(code, "2015-05-05").andExpect(content().string(containsString("ne correspondent pas")));
        confirmerInvitation(sami.id(), true).andExpect(redirectedUrl("/parents/code"));
        verifierInvitation(" " + code.toLowerCase().replace("-", " "), naissance)
            .andExpect(content().string(containsString(sami.orthophoniste())))
            .andExpect(content().string(containsString("Le paiement est simulé")));
        confirmerInvitation(YOUSSEF, true).andExpect(redirectedUrl("/parents/code"));
        confirmerInvitation(sami.id(), false).andExpect(content().string(containsString("Votre accord")));
        assertEquals(1, patients.patientsDe(parent).size());
        assertEquals(code, patients.codeParent(sami.id()).orElseThrow());
        assertTrue(patients.parIdentifiant(sami.identifiant()).isEmpty());
        confirmerInvitation(sami.id(), true).andExpect(redirectedUrl("/parents?enfant=" + sami.id()));
        assertEquals(List.of(YOUSSEF, sami.id()), patients.patientsDe(parent).stream().map(Patient::id).toList());
        confirmerInvitation(sami.id(), true).andExpect(redirectedUrl("/parents/code"));
        verifierInvitation(code, naissance).andExpect(content().string(containsString("ne correspondent pas")));

        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get(fiche).session(session)).andExpect(content().string(containsString(sami.identifiant())));
        mvc.perform(get(fiche + "/invitation").session(session)).andExpect(redirectedUrl(fiche));
        entrer(sami.identifiant()).andExpect(redirectedUrl("/enfant"));

        // Un ajout fait par erreur s'annule tant que le parent n'a pas rejoint
        connecter("orthophoniste", motDePasseOrtho);
        ajouter("Erreur", naissance);
        Patient erreur = patients.patientsDe(ortho).get(4);
        mvc.perform(post("/orthophoniste/patients/" + erreur.id() + "/annulation").session(session)).andExpect(redirectedUrl("/orthophoniste"));
        assertEquals(4, patients.patientsDe(ortho).size());
    }

    private ResultActions ajouter(String prenom, String naissance) throws Exception {
        return mvc.perform(post("/orthophoniste/ajout").param("prenom", prenom).param("nom", "Ben Salah")
            .param("naissance", naissance).session(session));
    }

    private ResultActions verifierInvitation(String code, String naissance) throws Exception {
        return mvc.perform(post("/parents/code").param("code", code).param("naissance", naissance)
            .session(session));
    }

    private ResultActions confirmerInvitation(String enfant, boolean accord) throws Exception {
        return mvc.perform(post("/parents/code/confirmer").param("enfant", enfant)
            .param("accord", String.valueOf(accord)).session(session));
    }

    @Test
    @DirtiesContext
    void leParentChoisitLOrthophonisteApresAvoirDecritSonEnfant() throws Exception {
        String choix = "/parents/inscription/orthophoniste";
        String septAns = LocalDate.now().minusYears(7).toString();
        connecter("parent", motDePasseParent);
        mvc.perform(get(choix).session(session)).andExpect(redirectedUrl("/parents/inscription")); // pas encore d'enfant
        mvc.perform(post(choix).param("orthophoniste", "o1").param("accord", "true").session(session))
            .andExpect(redirectedUrl("/parents/inscription"));

        mvc.perform(post("/parents/inscription").param("prenom", "Zoé").param("nom", "Ben Salah").param("naissance", septAns)
            .param("orthophoniste", "o2").session(session)).andExpect(redirectedUrl(choix));
        // Il vient de la page de Karim : les critères proposés au départ ne le cachent pas
        String venuDeKarim = mvc.perform(get(choix).session(session)).andExpect(status().isOk())
            .andExpect(content().string(containsString("Karim Trabelsi")))
            .andExpect(content().string(containsString("value=\"Retard de langage\" selected")))
            .andReturn().getResponse().getContentAsString();
        assertTrue(venuDeKarim.matches("(?s).*<input[^>]*value=\"o2\"[^>]*checked.*"), "choix gardé");
        String page = mvc.perform(get(choix).param("besoin", "Articulation").session(session)).andExpect(status().isOk())
            .andExpect(content().string(containsString("Zoé")))
            .andExpect(content().string(containsString("Elle explique tout clairement"))) // un avis
            .andReturn().getResponse().getContentAsString();
        // Classés par recommandation. Karim n'a pas la spécialité articulation : il n'est pas montré (voir RecommandationTest)
        assertFalse(page.contains("Karim Trabelsi"));
        int precedent = -1;
        for (String nom : List.of("Amel Ben Ali", "Sonia Mejri", "Hatem Jlassi")) {
            assertTrue(page.indexOf(nom) > precedent, nom);
            precedent = page.indexOf(nom);
        }
        mvc.perform(get("/parents/inscription").session(session)).andExpect(content().string(containsString("value=\"Zoé\""))); // Modifier

        // L'enfant en cours d'inscription ne passe pas au compte suivant
        connecter("parent2", motDePasseParent2);
        mvc.perform(get(choix).session(session)).andExpect(redirectedUrl("/parents/inscription"));
    }

    @Test
    @DirtiesContext
    void unOrthophonisteCreeSonCompteEtSonProfil() throws Exception {
        String motDePasse = "nuage forêt cuivre tulipe";
        mvc.perform(get("/inscription").param("espace", "orthophoniste").session(session))
            .andExpect(content().string(containsString("Créer un compte orthophoniste")));
        creerOrthophoniste("Dr. Ines Gharbi", "orthophoniste", motDePasse)
            .andExpect(content().string(containsString("déjà pris")))
            .andExpect(content().string(containsString("Créer un compte orthophoniste"))); // reste dans le bon espace
        creerOrthophoniste("Dr. Ines Gharbi", "ines", motDePasse).andExpect(redirectedUrl("/orthophoniste/profil"));
        Compte ines = new Compte("ines", "", Compte.Role.ORTHOPHONISTE);

        // Sans profil : aucun patient, invisible pour les parents
        mvc.perform(get("/orthophoniste").session(session))
            .andExpect(content().string(containsString("Votre profil est vide")))
            .andExpect(content().string(not(containsString("Lina Mansour"))));
        mvc.perform(get("/orthophoniste/ajout").session(session)).andExpect(redirectedUrl("/orthophoniste/profil"));
        mvc.perform(get("/orthophoniste/avis").session(session)).andExpect(redirectedUrl("/orthophoniste/profil"));
        mvc.perform(get("/parents").session(session)).andExpect(redirectedUrl("/connexion?espace=parent"));
        assertEquals(4, patients.orthophonistes().size());

        int debut = LocalDate.now().getYear() - 9;
        publierProfil(debut + 20, "Articulation", "Bonjour").andExpect(content().string(containsString("année de vos débuts")));
        publierProfil(debut, "Autisme", "Bonjour").andExpect(content().string(containsString("au moins une spécialité")));
        publierProfil(debut, "Articulation", " ").andExpect(content().string(containsString("la présentation")))
            .andExpect(content().string(containsString("value=\"Nabeul\""))); // la saisie est gardée
        assertEquals(4, patients.orthophonistes().size());
        publierProfil(debut, "Articulation", "Je joue <beaucoup>").andExpect(redirectedUrl("/orthophoniste/profil"));
        publierProfil(debut, "Bégaiement", "Je joue <toujours>"); // modifier ne crée pas une deuxième fiche
        assertEquals(5, patients.orthophonistes().size());
        Orthophoniste fiche = patients.orthophonistesDe(ines).get(0);
        assertFalse(fiche.verifie());

        // Le parent lit l'expérience, choisit, et l'enfant arrive chez elle
        connecter("parent", motDePasseParent);
        mvc.perform(post("/parents/inscription").session(session).param("prenom", "Zoé").param("nom", "Ben Salah")
            .param("naissance", LocalDate.now().minusYears(12).toString()));
        mvc.perform(get("/parents/inscription/orthophoniste").param("langue", "Arabe").param("besoin", "Bégaiement").session(session))
            .andExpect(content().string(containsString("Dr. Ines Gharbi")))
            .andExpect(content().string(containsString("9 ans d&#39;expérience")))
            .andExpect(content().string(containsString("Je joue &lt;toujours&gt;")))
            .andExpect(content().string(containsString("Diplôme pas encore vérifié")));
        mvc.perform(get("/parents/orthophonistes/" + fiche.id()).session(session)).andExpect(content().string(containsString("Nabeul")));
        mvc.perform(post("/parents/inscription/orthophoniste").param("orthophoniste", fiche.id()).param("accord", "true").session(session))
            .andExpect(status().is3xxRedirection());
        assertEquals(List.of("Zoé"), patients.patientsDe(ines).stream().map(Patient::prenom).toList());

        // Changer de diplôme retire la vérification, changer la présentation non
        Compte amel = new Compte("orthophoniste", "", Compte.Role.ORTHOPHONISTE);
        ProfilOrthophoniste avant = patients.orthophonistesDe(amel).get(0).profil();
        patients.enregistrerProfil(amel, new ProfilOrthophoniste("Ariana", avant.debut(), avant.diplome(), avant.specialites(), avant.langues(), "Nouveau"));
        assertTrue(patients.orthophonistesDe(amel).get(0).verifie());
        patients.enregistrerProfil(amel, new ProfilOrthophoniste("Ariana", avant.debut(), "Autre", avant.specialites(), avant.langues(), "Nouveau"));
        assertFalse(patients.orthophonistesDe(amel).get(0).verifie());
    }

    @Test
    @DirtiesContext
    void formuleGratuiteAvecLIaPuisOrthophoniste() throws Exception {
        Compte parent = new Compte("parent", "", Compte.Role.PARENT);
        Compte amel = new Compte("orthophoniste", "", Compte.Role.ORTHOPHONISTE);
        String formule = "/parents/inscription/formule";
        mvc.perform(get("/")).andExpect(content().string(containsString("Formule gratuite")))
            .andExpect(content().string(containsString("12,350 DT")));
        connecter("parent", motDePasseParent);
        mvc.perform(get(formule).session(session)).andExpect(redirectedUrl("/parents/inscription")); // pas encore d'enfant
        mvc.perform(post(formule).param("accord", "true").session(session)).andExpect(redirectedUrl("/parents/inscription"));
        mvc.perform(post("/parents/inscription").session(session).param("prenom", "Zoé").param("nom", "Ben Salah")
            .param("naissance", LocalDate.now().minusYears(7).toString())).andExpect(redirectedUrl(formule));
        mvc.perform(get(formule).session(session)).andExpect(content().string(containsString("Commencer gratuitement")));
        mvc.perform(post(formule).session(session)).andExpect(content().string(containsString("Votre accord")));
        assertEquals(1, patients.patientsDe(parent).size());
        mvc.perform(post(formule).param("accord", "true").session(session)).andExpect(status().is3xxRedirection());

        // Aucun orthophoniste ne voit l'enfant, et son parent n'en note aucun de plus
        Patient zoe = patients.patientsDe(parent).get(1);
        assertFalse(zoe.isSuivi());
        assertEquals(3, patients.patientsDe(amel).size());
        assertEquals(1, patients.orthophonistesDe(parent).size());

        // L'IA prépare la séance du son choisi
        String page = "/parents?enfant=" + zoe.id();
        mvc.perform(get(page).session(session)).andExpect(content().string(containsString("Préparer avec l'IA")))
            .andExpect(content().string(not(containsString("Prochain rendez-vous"))));
        mvc.perform(post("/parents/enfants/" + zoe.id() + "/seance").param("son", "fr-s").session(session)).andExpect(redirectedUrl(page + "#seance"));
        mvc.perform(get(page).session(session)).andExpect(content().string(containsString("soleil")));
        mvc.perform(post("/parents/enfants/" + zoe.id() + "/seance").param("son", "ar-ش").session(session));
        mvc.perform(get(page).session(session)).andExpect(content().string(containsString("عُشٌّ")));
        mvc.perform(post("/parents/enfants/" + zoe.id() + "/seance").param("son", "fr-x").session(session)).andExpect(status().isNotFound());
        // Les mots d'un enfant suivi restent choisis par son orthophoniste, et l'enfant d'un autre est introuvable
        mvc.perform(post("/parents/enfants/" + YOUSSEF + "/seance").param("son", "fr-s").session(session)).andExpect(status().isNotFound());
        mvc.perform(post("/parents/enfants/" + LINA + "/seance").param("son", "fr-s").session(session)).andExpect(status().isNotFound());
        mvc.perform(get("/parents/enfants/" + LINA + "/orthophoniste").session(session)).andExpect(status().isNotFound());

        entrer(zoe.identifiant());
        mvc.perform(get("/exercice").session(session)).andExpect(content().string(containsString("sa")));
        terminer();
        mvc.perform(get("/bilan").session(session)).andExpect(content().string(containsString("Tes parents peuvent voir")))
            .andExpect(content().string(not(containsString("Ton orthophoniste"))));

        // Formule payante : même enfant, même identifiant, et l'orthophoniste voit ses séances
        connecter("parent", motDePasseParent);
        String choix = "/parents/enfants/" + zoe.id() + "/orthophoniste";
        mvc.perform(get("/parents/orthophonistes/o1").session(session)).andExpect(content().string(containsString("Choisir pour")));
        mvc.perform(get(choix).param("choisi", "o1").session(session)).andExpect(content().string(containsString("y compris ceux des séances passées")));
        mvc.perform(post(choix).param("orthophoniste", "o9").param("accord", "true").session(session)).andExpect(content().string(containsString("Choisissez")));
        mvc.perform(post(choix).param("orthophoniste", "o1").session(session)).andExpect(content().string(containsString("Votre accord")));
        assertEquals(3, patients.patientsDe(amel).size());
        mvc.perform(post(choix).param("orthophoniste", "o1").param("accord", "true").session(session)).andExpect(redirectedUrl(page));
        mvc.perform(get(page).session(session)).andExpect(content().string(containsString("Prochain rendez-vous")));
        mvc.perform(get(choix).session(session)).andExpect(redirectedUrl(page)); // déjà suivi
        Patient suivie = patients.trouver(amel, zoe.id()).orElseThrow();
        assertEquals(zoe.identifiant(), suivie.identifiant());
        connecter("orthophoniste", motDePasseOrtho);
        mvc.perform(get("/orthophoniste/patients/" + zoe.id()).session(session)).andExpect(status().isOk());
    }

    private ResultActions creerOrthophoniste(String nom, String identifiant, String motDePasse) throws Exception {
        return mvc.perform(post("/inscription").session(session).param("espace", "orthophoniste")
            .param("nom", nom).param("identifiant", identifiant).param("motDePasse", motDePasse));
    }

    private ResultActions publierProfil(int debut, String specialite, String presentation) throws Exception {
        return mvc.perform(post("/orthophoniste/profil").session(session).param("ville", "Nabeul").param("debut", String.valueOf(debut))
            .param("diplome", "Licence").param("specialites", specialite).param("langues", "Arabe").param("presentation", presentation));
    }

    private ResultActions entrer(String identifiant) throws Exception {
        return mvc.perform(post("/enfant/entree").param("identifiant", identifiant).session(session));
    }

    private ResultActions connecter(String identifiant, String motDePasse) throws Exception {
        return mvc.perform(post("/connexion").param("identifiant", identifiant).param("motDePasse", motDePasse)
            .param("espace", "orthophoniste").session(session));
    }

    private void noter(String rendezVous, String message) throws Exception {
        mvc.perform(post("/orthophoniste/patients/" + YOUSSEF + "/suivi").param("prochaineSeance", rendezVous).param("messageParents", message).session(session));
    }

    private ResultActions donner(String son, String exercices) throws Exception {
        return mvc.perform(post("/orthophoniste/patients/" + YOUSSEF + "/programme").param("langue", "fr").param("son", son)
            .param("exercices", exercices).session(session));
    }

    private void terminer() throws Exception {
        mvc.perform(post("/bilan").session(session)).andExpect(redirectedUrl("/bilan"));
    }

    private void demarrer(String langue) throws Exception {
        mvc.perform(post("/enfant/nouvelle").param("langue", langue).session(session))
            .andExpect(redirectedUrl("/enfant"));
    }

    private ResultActions continuer(int etape) throws Exception {
        return mvc.perform(post("/exercice/suite").param("etape", String.valueOf(etape)).session(session));
    }

    private ResultActions analyser(int etape) throws Exception {
        return mvc.perform(multipart("/api/analyser-audio")
                .file(new MockMultipartFile("audio", "lecture.webm", "audio/webm", new byte[]{1}))
                .param("etape", String.valueOf(etape))
                .session(session))
            .andExpect(status().isOk());
    }
}
