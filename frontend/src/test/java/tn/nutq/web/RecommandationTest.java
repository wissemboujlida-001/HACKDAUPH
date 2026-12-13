package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tn.nutq.web.compte.AvisEnBase;
import tn.nutq.web.compte.OrthophonistesEnBase;
import tn.nutq.web.model.Avis;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.ProfilOrthophoniste;
import tn.nutq.web.model.Recommandation;
import tn.nutq.web.model.Recommandation.Criteres;
import tn.nutq.web.model.Recommandation.Sens;
import tn.nutq.web.model.Reputation;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/**
 * Nutq Plus : un orthophoniste crée son compte et son profil, puis les parents le trouvent dans la liste
 * classée par recommandation. Profils et avis sont gardés dans la base de données.
 */
// nutq.test.recommandation : un contexte à part, avec sa propre base, pour ne pas changer celle des autres tests
@SpringBootTest(properties = {"nutq.test.recommandation=true",
    "nutq.demo.parent.identifiant=parent", "nutq.demo.parent2.identifiant=parent2",
    "nutq.demo.orthophoniste.identifiant=orthophoniste", "nutq.demo.orthophoniste2.identifiant=orthophoniste2"})
@AutoConfigureMockMvc
class RecommandationTest {

    private static final Pattern NOM = Pattern.compile("data-nom(?:=\"\")?>([^<]+)</strong>");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcClient base;

    @Value("${nutq.demo.parent.mot-de-passe}")
    private String motDePasseParent;

    // ---------- Le calcul, sans le site ----------

    @Test
    void laLangueLaSpecialiteEtLaVilleDeLEnfantComptent() {
        Reputation tunis = reputation(orthophoniste("a", "Tunis", List.of("Articulation"), List.of("Arabe"), true), 5, 5, 4, 4, 5);
        Reputation anglais = reputation(orthophoniste("b", "Sfax", List.of("Articulation"), List.of("Anglais"), true), 5, 5, 5, 5, 5, 5, 5);
        Reputation nouveau = reputation(orthophoniste("c", " tunis ", List.of("Articulation", "Bégaiement"), List.of("Arabe", "Français"), false));
        Criteres criteres = Criteres.lire("arabe", List.of("Tunis"), "Articulation");

        List<Recommandation> classement = Recommandation.classer(List.of(anglais, nouveau, tunis), criteres);
        // « b » a les meilleurs avis, mais ne parle pas la langue de l'enfant : il n'est pas montré
        assertEquals(List.of("a", "c"), ids(classement));
        assertEquals(84, classement.get(0).score());
        assertEquals(50, classement.get(1).score());

        // Il faut correspondre à tous les critères ; un seul des gouvernorats choisis suffit
        List<Reputation> tous = List.of(anglais, nouveau, tunis);
        assertEquals(List.of("c"), ids(Recommandation.classer(tous, Criteres.lire("Arabe", List.of(), "Bégaiement"))));
        assertEquals(List.of(), ids(Recommandation.classer(tous, Criteres.lire("Arabe", List.of("Sfax"), "Articulation"))));
        assertEquals(List.of("a", "c"), ids(Recommandation.classer(tous, Criteres.lire("Arabe", List.of("Sfax", "Tunis"), "Articulation"))));

        // Chaque place s'explique, avec ou sans avis
        List<String> raisons = classement.get(1).raisons().stream().map(Recommandation.Raison::texte).toList();
        assertEquals(List.of("Parle arabe", "Spécialité : articulation", "Cabinet à tunis",
            "Nouveau : pas encore d'avis de parents", "Diplôme pas encore vérifié"), raisons);
        assertTrue(classement.get(0).raisons().contains(new Recommandation.Raison(Sens.POUR, "Noté 4,6/5 par 5 parents")));
    }

    @Test
    void unNouvelOrthophonisteASaChance() {
        Reputation unSeulAvis = reputation(orthophoniste("un", "Tunis", List.of("Articulation"), List.of("Arabe"), true), 5);
        Reputation nouveau = reputation(orthophoniste("nouveau", "Tunis", List.of("Articulation"), List.of("Arabe"), true));
        Reputation malNote = reputation(orthophoniste("mal", "Tunis", List.of("Articulation"), List.of("Arabe"), true), 2, 2, 2);
        assertEquals("", Criteres.lire("Anglais", List.of(), "Autisme").langue()); // pas proposé aux parents
        Criteres aucun = Criteres.lire(null, null, null);

        List<Recommandation> classement = Recommandation.classer(List.of(malNote, nouveau, unSeulAvis), aucun);
        assertEquals(List.of("un", "nouveau", "mal"), classement.stream().map(r -> r.reputation().orthophoniste().id()).toList());
        assertEquals(List.of(78, 70, 55), classement.stream().map(Recommandation::score).toList());
    }

    @Test
    void seulesLesValeursProposeesSontGardees() {
        assertEquals(new Criteres("", List.of(), ""), Criteres.lire("klingon", List.of("Paris", ""), "<b>Magie</b>"));
        assertEquals(new Criteres("Français", List.of("Gabès", "Le Kef"), "Bégaiement"),
            Criteres.lire(" francais ", List.of("le kef", "GABES"), "begaiement"));
        assertEquals(List.of("Gabès"), Recommandation.sansCabinet(List.of("Gabès", "Tunis"), List.of(
            orthophoniste("1", " tunis ", List.of("Articulation"), List.of("Arabe"), true))));
    }

    // ---------- Dans le site ----------

    @Test
    void unOrthophonisteCreeSonCompteEtLesParentsLeTrouventDansLeClassement() throws Exception {
        // 1. L'orthophoniste crée son compte et remplit son profil
        MockHttpSession ortho = new MockHttpSession();
        mvc.perform(post("/inscription").session(ortho).param("espace", "orthophoniste").param("nom", "Dr. Ines Gharbi")
                .param("identifiant", "ines@exemple.tn").param("motDePasse", "nuage forêt cuivre tulipe"))
            .andExpect(redirectedUrl("/orthophoniste/profil"));
        mvc.perform(post("/orthophoniste/profil").session(ortho).param("ville", "Nabeul")
                .param("debut", String.valueOf(LocalDate.now().getYear() - 3)).param("diplome", "Licence en orthophonie")
                .param("specialites", "Articulation").param("specialites", "Bégaiement")
                .param("langues", "Arabe").param("langues", "Anglais").param("presentation", "Je travaille par le jeu."))
            .andExpect(redirectedUrl("/orthophoniste/profil"));

        // Sa fiche est dans la base : une nouvelle lecture, comme après un redémarrage, la retrouve
        OrthophonistesEnBase.Fiche fiche = new OrthophonistesEnBase(base).toutes().stream()
            .filter(f -> f.compte().equals("ines@exemple.tn")).findFirst().orElseThrow();
        assertEquals("o5", fiche.orthophoniste().id());
        assertEquals(List.of("Articulation", "Bégaiement"), fiche.orthophoniste().profil().specialites());
        assertEquals(List.of("Arabe", "Anglais"), fiche.orthophoniste().profil().langues());
        assertFalse(fiche.orthophoniste().verifie());

        // 2. Un parent inscrit Zoé et arrive au choix de Nutq Plus : articulation proposée par défaut
        MockHttpSession parent = new MockHttpSession();
        mvc.perform(post("/connexion").session(parent).param("identifiant", "parent").param("motDePasse", motDePasseParent)
            .param("espace", "parent")).andExpect(redirectedUrl("/parents"));
        mvc.perform(post("/parents/inscription").session(parent).param("prenom", "Zoé").param("nom", "Ben Salah")
            .param("naissance", LocalDate.now().minusYears(8).toString())).andExpect(redirectedUrl("/parents/inscription/formule"));
        String adresse = "/parents/inscription/orthophoniste";

        String page = page(get(adresse).session(parent));
        assertEquals(List.of("Dr. Amel Ben Ali", "Dr. Sonia Mejri", "Dr. Hatem Jlassi"), noms(page)); // Karim : pas cette spécialité. Ines : pas le français
        assertTrue(page.contains("Le plus recommandé"));
        assertFalse(page.contains("/100") || page.contains("classement est calculé")); // le calcul reste interne
        assertTrue(page.contains("value=\"Articulation\" selected"), page);
        assertTrue(page.contains("Nouveau : pas encore d&#39;avis de parents"));

        // 3. Seulement les choix de Nutq
        assertTrue(page.contains("value=\"Français\" selected"));
        for (String retire : List.of("Peu importe", "value=\"Anglais\"", "value=\"Bilinguisme\"", "value=\"Surdité\"", "value=\"Autisme\"")) {
            assertFalse(page.contains(retire), retire);
        }
        for (String propose : List.of("Arabe", "Retard de langage", "Bégaiement", "Problèmes de lecture")) {
            assertTrue(page.contains("value=\"" + propose + "\""), propose);
        }
        // Les 24 gouvernorats, avec plusieurs choix possibles
        assertEquals(24, page.split("type=\"checkbox\" name=\"ville\"", -1).length - 1);

        // 4. Bégaiement en arabe : Karim et Ines. Avec Nabeul : Ines seule. Une ville inventée est ignorée.
        page = page(get(adresse).param("besoin", "Bégaiement").param("langue", "Arabe").session(parent));
        assertEquals(List.of("Dr. Karim Trabelsi", "Dr. Ines Gharbi"), noms(page));
        assertTrue(page.contains("Diplôme pas encore vérifié"));
        page = page(get(adresse).param("besoin", "Bégaiement").param("langue", "Arabe").param("ville", "Nabeul").session(parent));
        assertEquals(List.of("Dr. Ines Gharbi"), noms(page));
        assertTrue(page.contains("Cabinet à Nabeul</span>"));
        assertTrue(page(get(adresse).param("ville", "Paris").session(parent)).contains("Toute la Tunisie</span>"));
        page = page(get(adresse).param("langue", "Arabe").param("ville", "Nabeul", "Le Kef").session(parent));
        assertTrue(page.contains(">Le Kef, Nabeul</span>"));
        assertTrue(page.contains("Pas encore d&#39;orthophoniste ici : Le Kef."));
        page = page(get(adresse).param("ville", "Le Kef").session(parent));
        assertEquals(List.of(), noms(page));
        assertTrue(page.contains("Aucun orthophoniste ne correspond à tous ces critères"));

        // 5. Une erreur (pas d'accord) garde les critères ; puis Zoé est inscrite chez Ines
        page = page(post(adresse).param("orthophoniste", "o5").param("langue", "Arabe").param("besoin", "Bégaiement").param("ville", "Nabeul")
            .session(parent));
        assertTrue(page.contains("Votre accord"));
        assertEquals(List.of("Dr. Ines Gharbi"), noms(page));
        mvc.perform(post(adresse).param("orthophoniste", "o5").param("accord", "true").session(parent))
            .andExpect(redirectedUrl("/parents?enfant=p5"));
    }

    @Test
    void lesAvisSontGardesDansLaBase() throws Exception {
        MockHttpSession parent = new MockHttpSession();
        mvc.perform(post("/connexion").session(parent).param("identifiant", "parent").param("motDePasse", motDePasseParent)
            .param("espace", "parent")).andExpect(redirectedUrl("/parents"));
        int avant = new AvisEnBase(base).avis("o1").size();
        // Youssef est suivi par Dr. Amel Ben Ali (o1) : son parent peut la noter
        mvc.perform(post("/parents/orthophonistes/o1/avis").session(parent).param("note", "4").param("commentaire", "Merci !"));
        List<Avis> apres = new AvisEnBase(base).avis("o1"); // une nouvelle lecture n'ajoute pas les avis de démonstration
        assertEquals(avant + 1, apres.size());
        assertEquals("Merci !", apres.get(0).commentaire());
        assertEquals(LocalDate.now(), apres.get(0).date());
    }

    private String page(MockHttpServletRequestBuilder requete) throws Exception {
        return mvc.perform(requete).andReturn().getResponse().getContentAsString();
    }

    /** Les orthophonistes dans l'ordre de la page. */
    private static List<String> noms(String page) {
        List<String> noms = new ArrayList<>();
        Matcher m = NOM.matcher(page);
        while (m.find()) {
            noms.add(m.group(1));
        }
        return noms;
    }

    private static List<String> ids(List<Recommandation> classement) {
        return classement.stream().map(r -> r.reputation().orthophoniste().id()).toList();
    }

    private static Orthophoniste orthophoniste(String id, String ville, List<String> specialites, List<String> langues, boolean verifie) {
        return new Orthophoniste(id, "Dr. " + id, new ProfilOrthophoniste(ville, 2015, "Licence", specialites, langues, "Bonjour"), verifie);
    }

    private static Reputation reputation(Orthophoniste o, int... notes) {
        return new Reputation(o, IntStream.of(notes).mapToObj(n -> new Avis("x" + n, n, "", LocalDate.now(), "")).toList());
    }
}
