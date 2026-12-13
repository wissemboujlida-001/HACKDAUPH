package tn.nutq.web.compte;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tn.nutq.web.model.Compte;
import tn.nutq.web.securite.AccesEspaces;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"nutq.mfa.active=true", "nutq.mfa.cle=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="})
@AutoConfigureMockMvc
class DoubleFacteurTest {
    @Autowired private MockMvc mvc;
    @Autowired private DoubleFacteur service;
    @Autowired private JdbcClient db;

    @Test
    void correspondAuVecteurRfc6238() {
        assertEquals("287082", Totp.code("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", 59 / 30));
    }

    @Test
    void cleLocalePersistanteEtLieeAuCompte(@TempDir Path dossier) {
        String chemin = dossier.resolve("nutq.key").toString();
        String secret = Totp.nouvelleCle();
        String chiffre = new ClesTotp("", chemin).chiffrer(secret, "essai", true);
        ClesTotp apresRedemarrage = new ClesTotp("", chemin);
        assertEquals(secret, apresRedemarrage.dechiffrer(chiffre, "essai"));
        assertThrows(IllegalStateException.class, () -> apresRedemarrage.dechiffrer(chiffre, "autre"));
    }

    @Test
    void accesAdulteApresPreuvePuisRecuperation() throws Exception {
        MockHttpSession session = new MockHttpSession();
        connexion(session);
        assertNull(session.getAttribute(AccesEspaces.COMPTE));
        mvc.perform(get("/parents").session(session)).andExpect(status().is3xxRedirection());
        var page = mvc.perform(get("/connexion/verification").session(session)).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store")).andReturn();
        var inscription = (DoubleFacteur.Defi) page.getModelAndView().getModel().get("defi");
        String premier = Totp.code(inscription.nouvelleCle(), Instant.now().getEpochSecond() / 30);
        MvcResult active = mvc.perform(post("/connexion/verification").session(session).param("code", premier))
            .andExpect(view().name("compte/codes-secours")).andReturn();
        assertNotNull(session.getAttribute(AccesEspaces.COMPTE));
        List<?> secours = (List<?>) active.getModelAndView().getModel().get("codes");
        assertEquals(8, secours.size());
        assertNotEquals(inscription.nouvelleCle(), db.sql("SELECT secret FROM facteur_totp WHERE compte='parent'").query(String.class).single());
        String empreinte = db.sql("SELECT empreinte FROM secours_totp WHERE compte='parent' LIMIT 1").query(String.class).single();
        assertFalse(secours.contains(empreinte));
        mvc.perform(get("/parents").session(session)).andExpect(status().isOk());
        mvc.perform(post("/deconnexion").session(session));
        assertTrue(session.isInvalid());

        MockHttpSession suivante = new MockHttpSession();
        connexion(suivante);
        mvc.perform(post("/connexion/verification").session(suivante).param("code", premier))
            .andExpect(view().name("compte/double-facteur")).andExpect(model().attributeExists("erreur"));
        String prochain = Totp.code(inscription.nouvelleCle(), Instant.now().getEpochSecond() / 30 + 1);
        mvc.perform(post("/connexion/verification").session(suivante).param("code", prochain))
            .andExpect(redirectedUrl("/parents"));

        MockHttpSession nouvelAppareil = new MockHttpSession();
        connexion(nouvelAppareil);
        mvc.perform(post("/connexion/verification").session(nouvelAppareil).param("code", secours.get(0).toString()))
            .andExpect(redirectedUrl("/connexion/verification"));
        assertNull(nouvelAppareil.getAttribute(AccesEspaces.COMPTE));
        MockHttpSession reutilisation = new MockHttpSession();
        connexion(reutilisation);
        mvc.perform(post("/connexion/verification").session(reutilisation).param("code", secours.get(0).toString()))
            .andExpect(model().attributeExists("erreur"));
        var remplacement = mvc.perform(get("/connexion/verification").session(nouvelAppareil)).andReturn();
        var defi = (DoubleFacteur.Defi) remplacement.getModelAndView().getModel().get("defi");
        String nouveauCode = Totp.code(defi.nouvelleCle(), Instant.now().getEpochSecond() / 30);
        mvc.perform(post("/connexion/verification").session(nouvelAppareil).param("code", nouveauCode))
            .andExpect(view().name("compte/codes-secours"));
        assertNotNull(nouvelAppareil.getAttribute(AccesEspaces.COMPTE));
    }

    @Test
    void essaisPartagesEntreConnexionsEtExpiration() {
        Compte ortho = new Compte("test-facteur", "Test", Compte.Role.ORTHOPHONISTE);
        DoubleFacteur.Defi initial = service.commencer(ortho, "/orthophoniste");
        DoubleFacteur.Defi expire = new DoubleFacteur.Defi(ortho, initial.destination(), 0, initial.nouvelleCle(), 0);
        assertFalse(service.verifier(expire, "000000").confirme());
        for (int i = 0; i < 5; i++) {
            assertFalse(service.verifier(service.commencer(ortho, initial.destination()), "invalide").confirme());
        }
        String correct = Totp.code(initial.nouvelleCle(), Instant.now().getEpochSecond() / 30);
        assertFalse(service.verifier(initial, correct).confirme());
        assertTrue(db.sql("SELECT bloque FROM facteur_totp WHERE compte=?").param(ortho.identifiant())
            .query(Long.class).single() > Instant.now().getEpochSecond());
    }

    private void connexion(MockHttpSession session) throws Exception {
        mvc.perform(post("/connexion").param("identifiant", "parent").param("motDePasse", "exemple-parent").session(session))
            .andExpect(redirectedUrl("/connexion/verification"));
    }
}
