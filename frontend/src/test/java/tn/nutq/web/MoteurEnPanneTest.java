package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import tn.nutq.web.moteur.EtatMoteur;
import tn.nutq.web.service.PropositionService;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Moteur IA activé mais arrêté (rien n'écoute sur le port 1) : le site reste utilisable, sans faux résultat.
 */
@SpringBootTest(properties = {"nutq.moteur.actif=true", "nutq.ai.engine.url=http://127.0.0.1:1",
    "nutq.demo.parent.identifiant=parent", "nutq.demo.parent2.identifiant=parent2",
    "nutq.demo.orthophoniste.identifiant=orthophoniste", "nutq.demo.orthophoniste2.identifiant=orthophoniste2"})
@AutoConfigureMockMvc
class MoteurEnPanneTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EtatMoteur etat;
    @Autowired
    private PropositionService propositions;

    @Value("${nutq.demo.parent.mot-de-passe}")
    private String motDePasseParent;

    @Test
    void sansMoteurLeSiteContinueEtPrevientLEnfant() throws Exception {
        mvc.perform(get("/etat-moteur")).andExpect(jsonPath("$.actif").value(true)).andExpect(jsonPath("$.disponible").value(false));
        assertFalse(etat.disponible());

        // Aucune séance automatique n'est créée avec les listes locales de démonstration.
        MockHttpSession lina = new MockHttpSession();
        mvc.perform(post("/enfant/entree").param("identifiant", "lina-5308").session(lina)).andExpect(redirectedUrl("/enfant"));
        for (String langue : new String[]{"fr", "ar"}) {
            mvc.perform(get("/enfant").param("langue", langue).session(lina))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(containsString("Réessayer")));
            mvc.perform(get("/exercice").session(lina)).andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString("data-mot="))));
            mvc.perform(post("/enfant/nouvelle").param("langue", langue).session(lina))
                .andExpect(status().isServiceUnavailable());
        }

        // Jamais une analyse inventée : 503, la page dit de réessayer
        MockMultipartFile audio = new MockMultipartFile("audio", "lecture.webm", "audio/webm", "OK".getBytes());
        mvc.perform(multipart("/api/analyser-audio").file(audio).param("etape", "1").session(lina))
            .andExpect(status().isServiceUnavailable());

        // La voix modèle ne vient pas : 503, la page prend la voix de l'appareil
        mvc.perform(get("/exercice/voix").param("texte", "rouge").session(lina)).andExpect(status().isServiceUnavailable());

        // Les autres espaces restent accessibles.
        assertEquals(0, propositions.proposer("fr", "ch", "mots").size());
        MockHttpSession parent = new MockHttpSession();
        mvc.perform(post("/connexion").param("identifiant", "parent").param("motDePasse", motDePasseParent)
            .param("espace", "parent").session(parent)).andExpect(redirectedUrl("/parents"));
        mvc.perform(get("/parents").session(parent)).andExpect(status().isOk());
    }
}
