package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** Avec un serveur d'e-mails (ici simulé) : le code part par e-mail et n'est jamais montré sur la page. */
@SpringBootTest(properties = {"nutq.verification.active=true", "nutq.verification.demo=true",
    "nutq.mail.expediteur=nutq@exemple.tn"})
@AutoConfigureMockMvc
class CourrielTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private JavaMailSender courrier;
    @Autowired private JdbcClient base;

    @Test
    void leCodePrecedentResteValableQuandLeRelaisRefuseLeRenvoi() throws Exception {
        var session = new MockHttpSession();
        String adresse = "renvoi@example.test";
        mvc.perform(post("/inscription").session(session).param("nom", "Sami Test").param("identifiant", adresse)
            .param("motDePasse", "plume verte cheval sable")).andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/inscription/verification").session(session)).andExpect(content().string(containsString("Le code est parti")));
        var precedent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(courrier).send(precedent.capture());
        var code = Pattern.compile("(\\d{6})").matcher(precedent.getValue().getText());
        assertTrue(code.find());
        base.sql("UPDATE compte SET code_envoye = DATEADD('MINUTE', -2, CURRENT_TIMESTAMP) WHERE identifiant = ?")
            .param(adresse).update();
        doThrow(new MailSendException("indisponible")).when(courrier).send(any(SimpleMailMessage.class));
        mvc.perform(post("/inscription/verification/renvoi").session(session)).andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/inscription/verification").session(session)).andExpect(content().string(containsString("id=\"erreur-code\"")))
            .andExpect(content().string(not(containsString("code-demonstration"))));
        mvc.perform(post("/inscription/verification").session(session).param("code", code.group(1)))
            .andExpect(redirectedUrl("/parents/inscription"));
        assertEquals(1, base.sql("SELECT nombre_envois FROM compte WHERE identifiant = ?").param(adresse)
            .query(Integer.class).single());
    }

    @Test
    void leCodePartParEmailEtOuvreLeCompte() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/inscription").session(session).param("espace", "parent").param("nom", "Mouna Haddad")
                .param("identifiant", "Mouna@Exemple.tn").param("motDePasse", "nuage forêt cuivre tulipe"))
            .andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/inscription/verification").session(session))
            .andExpect(content().string(containsString("Le code est parti")))
            .andExpect(content().string(not(containsString("code-demonstration"))));

        ArgumentCaptor<SimpleMailMessage> envoye = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(courrier).send(envoye.capture());
        assertArrayEquals(new String[]{"mouna@exemple.tn"}, envoye.getValue().getTo());
        assertEquals("nutq@exemple.tn", envoye.getValue().getFrom());
        Matcher code = Pattern.compile("(\\d{6})").matcher(envoye.getValue().getText());
        assertTrue(code.find());
        assertFalse(envoye.getValue().getSubject().contains(code.group(1)));

        mvc.perform(post("/inscription/verification").param("code", code.group(1)).session(session))
            .andExpect(redirectedUrl("/parents/inscription"));
    }

    @Test
    void unEchecSmtpRestePriveEtPermetUneNouvelleTentative() throws Exception {
        doThrow(new MailSendException("Relais de test momentanément indisponible")).doNothing()
            .when(courrier).send(any(SimpleMailMessage.class));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/inscription").session(session).param("espace", "parent").param("nom", "Selma Ben Ali")
                .param("identifiant", "selma@example.test").param("motDePasse", "nuage forêt cuivre tulipe"))
            .andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/inscription/verification").session(session))
            .andExpect(content().string(containsString("id=\"erreur-code\"")))
            .andExpect(content().string(not(containsString("code-demonstration"))))
            .andExpect(content().string(not(containsString("Le code est parti"))));
        mvc.perform(post("/inscription/verification/renvoi").session(session))
            .andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/inscription/verification").session(session))
            .andExpect(content().string(containsString("Le code est parti")))
            .andExpect(content().string(not(containsString("code-demonstration"))));
        verify(courrier, times(2)).send(any(SimpleMailMessage.class));
    }
}
