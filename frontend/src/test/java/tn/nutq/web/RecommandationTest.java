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
        Criteres criteres = Criteres.lire("arabe", "Tunis", "Articulation", List.of("Sfax", "Tunis"));

        List<Recommandation> classement = Recommandation.classer(List.of(anglais, nouveau, tunis), criteres);
        assertEquals(List.of("a", "c", "b"), classement.stream().map(r -> r.reputation().orthophoniste().id()).toList());
        assertEquals(92, classement.get(0).score());
        assertEquals(75, classement.get(1).score());

        // Les meilleurs avis ne suffisent pas s'il ne parle pas la langue de l'enfant
        Recommandation b = classement.get(2);
        assertFalse(b.parleLaLangue());
        assertEquals(new Recommandation.Raison(Sens.CONTRE, "Ne parle pas arabe"), b.raisons().get(0));

        // Chaque place s'explique, avec ou sans avis
        List<String> raisons = classement.get(1).raisons().stream().map(Recommandation.Raison::texte).toList();
        assertEquals(List.of("Parle arabe", "Spécialité : articulation", "Nouveau : pas encore d'avis de parents",
            "Cabinet à tunis", "Diplôme pas encore vérifié"), raisons);
        assertTrue(classement.get(0).raisons().contains(new Recommandation.Raison(Sens.POUR, "Noté 4,6/5 par 5 parents")));
    }

    @Test
    void unNouvelOrthophonisteASaChance() {
        Reputation unSeulAvis = reputation(orthophoniste("un", "Tunis", List.of("Autisme"), List.of("Arabe"), true), 5);
        Reputation nouveau = reputation(orthophoniste("nouveau", "Tunis", List.of("Autisme"), List.of("Arabe"), true));
        Reputation malNote = reputation(orthophoniste("mal", "Tunis", List.of("Autisme"), List.of("Arabe"), true), 2, 2, 2);
        Criteres aucun = Criteres.lire(null, null, null, List.of());

        List<Recommandation> classement = Recommandation.classer(List.of(malNote, nouveau, unSeulAvis), aucun);
        assertEquals(List.of("un", "nouveau", "mal"), classement.stream().map(r -> r.reputation().orthophoniste().id()).toList());
        assertEquals(List.of(78, 70, 55), classement.stream().map(Recommandation::score).toList());
        assertEquals(List.of("Avis des parents", "Diplôme vérifié"),
            Recommandation.bareme(aucun).stream().map(Recommandation.Critere::nom).toList());
    }

    @Test
    void seulesLesValeursProposeesSontGardees() {
        assertEquals(new Criteres("", "", ""), Criteres.lire("klingon", "Paris", "<b>Magie</b>", List.of("Tunis")));
        assertEquals(new Criteres("Français", "Gabès", "Bégaiement"),
            Criteres.lire(" francais ", "GABES", "begaiement", List.of("Gabès", "Tunis")));
        assertEquals(List.of("Gabès", "Sfax", "Tunis"), Recommandation.villes(List.of(
            orthophoniste("1", "Tunis", List.of("Autisme"), List.of("Arabe"), true),
            orthophoniste("2", "Sfax", List.of("Autisme"), List.of("Arabe"), true),
            orthophoniste("3", "tunis", List.of("Autisme"), List.of("Arabe"), true),
            orthophoniste("4", "Gabès", List.of("Autisme"), List.of("Arabe"), true))));
    }

    // ---------- Dans le site ----------

    @Test
    void unOrthophonisteCreeSonCompteEtLesParentsLeTrouventDansLeClassement() throws Exception {
        // 1. L'orthophoniste crée son compte et remplit son profil
        MockHttpSession ortho = new MockHttpSession();
        mvc.perform(post("/inscription").session(ortho).param("espace", "orthophoniste").param("nom", "Dr. Ines Gharbi")
                .param("identifiant", "ines@exemple.tn").param("motDePasse", "UnBonMotDePasse!"))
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
        assertEquals(List.of("Dr. Amel Ben Ali", "Dr. Sonia Mejri", "Dr. Hatem Jlassi", "Dr. Ines Gharbi", "Dr. Karim Trabelsi"), noms(page));
        assertTrue(page.contains("Le plus recommandé"));
        assertTrue(page.contains("value=\"Articulation\" selected"), page);
        assertTrue(page.contains("Nouveau : pas encore d&#39;avis de parents"));
        assertTrue(page.contains("Diplôme pas encore vérifié"));

        // 3. Zoé parle anglais : ceux qui ne le parlent pas passent à part, à la fin
        page = page(get(adresse).param("langue", "Anglais").param("besoin", "Articulation").param("ville", "").session(parent));
        assertEquals(List.of("Dr. Sonia Mejri", "Dr. Ines Gharbi", "Dr. Amel Ben Ali", "Dr. Hatem Jlassi", "Dr. Karim Trabelsi"), noms(page));
        int aPart = page.indexOf("Ne parlent pas anglais");
        assertTrue(page.indexOf("Dr. Ines Gharbi") < aPart && aPart < page.indexOf("Dr. Amel Ben Ali"));
        assertTrue(page.contains("Ne parle pas anglais"));

        // 4. Bégaiement, cabinet à Nabeul, et une ville inventée est ignorée
        page = page(get(adresse).param("besoin", "Bégaiement").param("langue", "").param("ville", "Nabeul").session(parent));
        assertEquals("Dr. Karim Trabelsi", noms(page).get(0)); // même score qu'Ines, mais des avis
        assertEquals("Dr. Ines Gharbi", noms(page).get(1));
        assertTrue(page.contains("Cabinet à Nabeul</span>"));
        assertTrue(page.contains("Cabinet à Tunis, pas à Nabeul"));
        assertTrue(page(get(adresse).param("ville", "Paris").session(parent)).contains("value=\"\" selected=\"selected\">Toutes les villes"));

        // 5. Une erreur (pas d'accord) garde les critères ; puis Zoé est inscrite chez Ines
        page = page(post(adresse).param("orthophoniste", "o5").param("langue", "Anglais").param("besoin", "").param("ville", "")
            .session(parent));
        assertTrue(page.contains("Votre accord"));
        assertEquals("Dr. Sonia Mejri", noms(page).get(0));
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

    private static Orthophoniste orthophoniste(String id, String ville, List<String> specialites, List<String> langues, boolean verifie) {
        return new Orthophoniste(id, "Dr. " + id, new ProfilOrthophoniste(ville, 2015, "Licence", specialites, langues, "Bonjour"), verifie);
    }

    private static Reputation reputation(Orthophoniste o, int... notes) {
        return new Reputation(o, IntStream.of(notes).mapToObj(n -> new Avis("x" + n, n, "", LocalDate.now(), "")).toList());
    }
}
