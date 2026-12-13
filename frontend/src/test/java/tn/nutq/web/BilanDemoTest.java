package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sans le moteur IA (démonstration) : la fiche et le bilan s'affichent, et les observations vont aux parents. */
@SpringBootTest(properties = {
    "nutq.demo.parent2.identifiant=parent2", "nutq.demo.orthophoniste.identifiant=orthophoniste"})
@AutoConfigureMockMvc
@DirtiesContext
class BilanDemoTest {

    @Autowired
    private MockMvc mvc;

    @Value("${nutq.demo.orthophoniste.mot-de-passe}")
    private String motDePasseOrtho;
    @Value("${nutq.demo.parent2.mot-de-passe}")
    private String motDePasseParent2;

    @Test
    void leBilanSAfficheSansMoteurEtLesObservationsVontAuxParents() throws Exception {
        MockHttpSession ortho = new MockHttpSession();
        mvc.perform(post("/connexion").param("identifiant", "orthophoniste").param("motDePasse", motDePasseOrtho)
            .param("espace", "orthophoniste").session(ortho));
        mvc.perform(get("/orthophoniste/patients/p2").session(ortho))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Statistiques des fautes")))
            .andExpect(content().string(containsString("lancé avec le moteur")))
            .andExpect(content().string(containsString("Aucune vidéo pour l'instant")));
        mvc.perform(get("/orthophoniste/patients/p2/bilan").session(ortho))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Bilan de")))
            .andExpect(content().string(containsString("Son « r »")))
            .andExpect(content().string(containsString("Ajouter une observation")));
        mvc.perform(post("/orthophoniste/patients/p2/bilan/observations").session(ortho).param("son", "Lecture des syllabes")
                .param("statut", "acquis").param("explication", "Lina découpe maintenant les mots de trois syllabes."))
            .andExpect(redirectedUrl("/orthophoniste/patients/p2/bilan#observations"));

        MockHttpSession parent = new MockHttpSession();
        mvc.perform(post("/connexion").param("identifiant", "parent2").param("motDePasse", motDePasseParent2)
            .param("espace", "parent").session(parent));
        mvc.perform(get("/parents?enfant=p2").session(parent))
            .andExpect(content().string(containsString("Lina découpe maintenant les mots de trois syllabes.")))
            .andExpect(content().string(containsString("Son « r »")));
    }
}
