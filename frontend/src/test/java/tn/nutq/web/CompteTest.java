package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tn.nutq.web.compte.CourrielVerification;
import tn.nutq.web.compte.SmsTransactionnel;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/**
 * Comptes en base de données, avec vérification de l'e-mail ou du téléphone (mode démonstration :
 * sans serveur d'envoi, le code est affiché sur la page).
 */
@SpringBootTest(properties = {"nutq.verification.active=true", "nutq.verification.demo=true",
    "nutq.demo.parent.identifiant=parent", "nutq.demo.orthophoniste.identifiant=orthophoniste"})
@AutoConfigureMockMvc
class CompteTest {

    private static final Pattern CODE = Pattern.compile("id=\"code-demonstration\"[^>]*>(\\d{6})<");
    private static final String MOT_DE_PASSE = "nuage forêt cuivre tulipe";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcClient base;
    @MockitoBean private CourrielVerification courrielLocal;
    @MockitoBean private SmsTransactionnel smsLocal;

    @Test
    void unParentCreeSonCompteEtLeVerifieAvecLeCodeEnvoyeParEmail() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/inscription").session(session))
            .andExpect(content().string(containsString("Adresse e-mail ou numéro de téléphone")));
        // Ni e-mail ni téléphone : refusé
        creer(session, "Sami", "sami").andExpect(content().string(containsString("Indiquez une adresse e-mail")));

        creer(session, "Sami Ben Salah", "sami@exemple.tn").andExpect(redirectedUrl("/inscription/verification"));
        String page = page(session);
        assertTrue(page.contains("s***@exemple.tn"), page);
        String code = code(page);

        // Le mot de passe et le code ne sont jamais en clair dans la base
        String enregistre = base.sql("SELECT mot_de_passe FROM compte WHERE identifiant = 'sami@exemple.tn'").query(String.class).single();
        assertTrue(enregistre.startsWith("pbkdf2-nfc$600000$") && !enregistre.contains(MOT_DE_PASSE));
        assertTrue(base.sql("SELECT code FROM compte WHERE identifiant = 'sami@exemple.tn'").query(String.class).single()
            .startsWith("pbkdf2-nfc$"));

        // Pas encore vérifié : la connexion renvoie vers le code, l'espace parents reste fermé
        MockHttpSession autre = new MockHttpSession();
        connecter(autre, "sami@exemple.tn", MOT_DE_PASSE).andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/parents").session(autre)).andExpect(redirectedUrl("/connexion?espace=parent"));
        connecter(autre, "sami@exemple.tn", "mauvais-mot-de-passe").andExpect(redirectedUrl("/connexion?espace=parent"));

        // Mauvais code, puis le bon
        String faux = code.equals("000000") ? "111111" : "000000";
        mvc.perform(post("/inscription/verification").param("code", faux).session(session))
            .andExpect(redirectedUrl("/inscription/verification"));
        assertTrue(page(session).contains("Encore 4 essais"));
        mvc.perform(post("/inscription/verification").param("code", code).session(session))
            .andExpect(redirectedUrl("/parents/inscription"));
        mvc.perform(get("/parents").session(session)).andExpect(content().string(containsString("Sami Ben Salah")));

        // Le compte est gardé et vérifié : connexion directe ; un deuxième compte avec le même e-mail est refusé
        connecter(new MockHttpSession(), "SAMI@exemple.tn", MOT_DE_PASSE).andExpect(redirectedUrl("/parents"));
        creer(new MockHttpSession(), "Autre", "sami@exemple.tn").andExpect(content().string(containsString("déjà pris")));
    }

    @Test
    void unOrthophonisteSeVerifieParTelephoneEtLesEssaisSontLimites() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/inscription").session(session).param("espace", "orthophoniste").param("nom", "Dr. Ines Gharbi")
                .param("identifiant", "+21622123456").param("motDePasse", MOT_DE_PASSE))
            .andExpect(redirectedUrl("/inscription/verification"));
        String page = page(session);
        assertTrue(page.contains("+2162*****56"), page);
        String premier = code(page);

        // Renvoi trop rapide : refusé, l'ancien code reste valable
        mvc.perform(post("/inscription/verification/renvoi").session(session));
        assertTrue(page(session).contains("Attendez quelques secondes"));

        // 5 mauvais essais : il faut un nouveau code
        String faux = premier.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/inscription/verification").param("code", faux).session(session));
        }
        mvc.perform(post("/inscription/verification").param("code", premier).session(session))
            .andExpect(redirectedUrl("/inscription/verification"));
        assertTrue(page(session).contains("Trop d&#39;essais"));

        // Code expiré
        base.sql("UPDATE compte SET code_essais = 0, code_expire = DATEADD('MINUTE', -1, CURRENT_TIMESTAMP) WHERE identifiant = '+21622123456'").update();
        mvc.perform(post("/inscription/verification").param("code", premier).session(session));
        assertTrue(page(session).contains("expiré"));

        // Nouveau code (après l'attente) : il ouvre l'espace orthophoniste
        base.sql("UPDATE compte SET code_envoye = DATEADD('MINUTE', -1, CURRENT_TIMESTAMP) WHERE identifiant = '+21622123456'").update();
        mvc.perform(post("/inscription/verification/renvoi").session(session)).andExpect(redirectedUrl("/inscription/verification"));
        String nouveau = code(page(session));
        mvc.perform(post("/inscription/verification").param("code", nouveau).session(session))
            .andExpect(redirectedUrl("/orthophoniste/profil"));
    }

    @Test
    void lesComptesDeDemonstrationSontDansLaBaseEtLaPageDeCodeEstProtegee() throws Exception {
        connecter(new MockHttpSession(), "parent", "exemple-parent").andExpect(redirectedUrl("/parents"));
        connecter(new MockHttpSession(), "orthophoniste", "exemple-orthophoniste").andExpect(redirectedUrl("/orthophoniste"));
        assertEquals(1, base.sql("SELECT COUNT(*) FROM compte WHERE cle = 'parent' AND verifie").query(Integer.class).single());
        mvc.perform(get("/inscription/verification")).andExpect(redirectedUrl("/connexion"));
        mvc.perform(post("/inscription/verification").param("code", "123456")).andExpect(redirectedUrl("/connexion"));
        mvc.perform(get("/connexion")).andExpect(content().string(containsString("Identifiant, e-mail ou téléphone")))
            .andExpect(content().string(not(containsString("code-demonstration"))));
    }

    @Test
    void leQuotaHoraireEstConserveQuandLeParentReprendLaVerification() throws Exception {
        var session = new MockHttpSession();
        String adresse = "renvois@example.test";
        creer(session, "Parent Essai", adresse).andExpect(redirectedUrl("/inscription/verification"));
        String dernier = code(page(session));
        base.sql("UPDATE compte SET nombre_envois=5, code_envoye=DATEADD('MINUTE', -1, CURRENT_TIMESTAMP) WHERE identifiant=?")
            .param(adresse).update();
        var reprise = new MockHttpSession();
        connecter(reprise, adresse, MOT_DE_PASSE).andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(post("/inscription/verification/renvoi").session(reprise));
        assertTrue(page(reprise).contains("cinq codes en une heure"));
        mvc.perform(post("/inscription/verification").param("code", dernier).session(reprise))
            .andExpect(redirectedUrl("/parents/inscription"));
    }

    private ResultActions creer(MockHttpSession session, String nom, String identifiant) throws Exception {
        return mvc.perform(post("/inscription").session(session).param("espace", "parent").param("nom", nom)
            .param("identifiant", identifiant).param("motDePasse", MOT_DE_PASSE));
    }

    private ResultActions connecter(MockHttpSession session, String identifiant, String motDePasse) throws Exception {
        return mvc.perform(post("/connexion").session(session).param("identifiant", identifiant)
            .param("motDePasse", motDePasse).param("espace", "parent"));
    }

    /** La page de vérification, avec les messages laissés par la redirection précédente. */
    private String page(MockHttpSession session) throws Exception {
        MvcResult r = mvc.perform(get("/inscription/verification").session(session)).andReturn();
        return r.getResponse().getContentAsString();
    }

    private static String code(String page) {
        Matcher m = CODE.matcher(page);
        assertTrue(m.find(), "code de démonstration absent de la page");
        return m.group(1);
    }
}
