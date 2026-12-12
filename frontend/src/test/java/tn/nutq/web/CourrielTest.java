package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** Avec un serveur d'e-mails (ici simulé) : le code part par e-mail et n'est jamais montré sur la page. */
@SpringBootTest(properties = {"nutq.verification.active=true", "nutq.verification.demo=false",
    "nutq.mail.expediteur=nutq@exemple.tn"})
@AutoConfigureMockMvc
class CourrielTest {

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private JavaMailSender courrier;

    @Test
    void leCodePartParEmailEtOuvreLeCompte() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(post("/inscription").session(session).param("espace", "parent").param("nom", "Mouna Haddad")
                .param("identifiant", "Mouna@Exemple.tn").param("motDePasse", "UnBonMotDePasse!"))
            .andExpect(redirectedUrl("/inscription/verification"));
        mvc.perform(get("/inscription/verification").session(session))
            .andExpect(content().string(containsString("Le code est parti")))
            .andExpect(content().string(not(containsString("code-demonstration"))));

        ArgumentCaptor<SimpleMailMessage> envoye = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(courrier).send(envoye.capture());
        assertArrayEquals(new String[]{"mouna@exemple.tn"}, envoye.getValue().getTo());
        Matcher code = Pattern.compile("(\\d{6})").matcher(envoye.getValue().getText());
        assertTrue(code.find());

        // Sans envoi de SMS configuré et sans mode démonstration, un téléphone est refusé avec un message clair
        MockHttpSession autre = new MockHttpSession();
        mvc.perform(post("/inscription").session(autre).param("espace", "parent").param("nom", "Ali Ben Ali")
            .param("identifiant", "+21655123456").param("motDePasse", "UnBonMotDePasse!"));
        mvc.perform(get("/inscription/verification").session(autre))
            .andExpect(content().string(containsString("SMS n&#39;est pas encore disponible")));

        mvc.perform(post("/inscription/verification").param("code", code.group(1)).session(session))
            .andExpect(redirectedUrl("/parents/inscription"));
    }
}
