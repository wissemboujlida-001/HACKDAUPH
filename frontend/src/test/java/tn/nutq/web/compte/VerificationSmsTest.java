package tn.nutq.web.compte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"nutq.verification.active=true", "nutq.verification.demo=true"})
@AutoConfigureMockMvc
class VerificationSmsTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean SmsTransactionnel sms;
    private HttpServer fournisseur;
    private URI adresse;
    private final AtomicReference<JsonNode> envoi = new AtomicReference<>();
    private final AtomicReference<String> reponseInfobip = new AtomicReference<>();
    private volatile int statut = 201;

    @BeforeEach
    void preparerLeFournisseurLocal() throws Exception {
        fournisseur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fournisseur.createContext("/", e -> {
            try (e) {
                boolean infobip = "/sms/3/messages".equals(e.getRequestURI().getPath());
                boolean valide = "POST".equals(e.getRequestMethod())
                    && e.getRequestURI().getQuery() == null
                    && (infobip ? "App cle-test".equals(e.getRequestHeaders().getFirst("Authorization"))
                        : "/v3/transactionalSMS/send".equals(e.getRequestURI().getPath())
                            && "cle-test".equals(e.getRequestHeaders().getFirst("api-key")))
                    && "application/json".equals(e.getRequestHeaders().getFirst("Content-Type"));
                envoi.set(json.readTree(e.getRequestBody()));
                String corps = infobip ? reponseInfobip.get()
                    : statut == 201 ? "{\"messageId\":123}" : "{\"message\":\"incident interne de test\"}";
                byte[] reponse = corps.getBytes(StandardCharsets.UTF_8);
                e.sendResponseHeaders(valide ? statut : 400, reponse.length);
                e.getResponseBody().write(reponse);
            }
        });
        fournisseur.start();
        adresse = URI.create("http://127.0.0.1:" + fournisseur.getAddress().getPort());
        var transport = brevo("cle-test", "Nutq");
        when(sms.configure()).thenReturn(true);
        doAnswer(i -> {
            transport.envoyer(i.getArgument(0), i.getArgument(1));
            return null;
        }).when(sms).envoyer(anyString(), anyString());
    }

    private SmsTransactionnel brevo(String cle, String expediteur) {
        var reglages = new MockEnvironment().withProperty("nutq.sms.fournisseur", "brevo")
            .withProperty("nutq.sms.brevo.cle", cle).withProperty("nutq.sms.brevo.expediteur", expediteur);
        return new SmsTransactionnel(json, reglages, adresse);
    }

    private SmsTransactionnel infobip(String base) {
        var reglages = new MockEnvironment().withProperty("nutq.sms.fournisseur", "infobip")
            .withProperty("nutq.sms.infobip.cle", "cle-test").withProperty("nutq.sms.infobip.base-url", base);
        return new SmsTransactionnel(json, reglages, adresse);
    }

    @AfterEach
    void arreterLeFournisseur() {
        fournisseur.stop(0);
    }

    @Test
    void leCodeEnvoyeAuNumeroTunisienConfirmeLeCompte() throws Exception {
        var session = new MockHttpSession();
        inscrire(session, "22123456");
        var demande = envoi.get();
        assertNotNull(demande);
        assertEquals("21622123456", demande.path("recipient").asText());
        assertEquals("Nutq", demande.path("sender").asText());
        assertEquals("transactional", demande.path("type").asText());
        var code = Pattern.compile("\\b([0-9]{6})\\b").matcher(demande.path("content").asText());
        assertTrue(code.find());
        mvc.perform(get("/inscription/verification").session(session))
            .andExpect(content().string(containsString("Le code est parti")))
            .andExpect(content().string(not(containsString("code-demonstration"))))
            .andExpect(content().string(not(containsString(code.group(1)))));
        mvc.perform(post("/inscription/verification").session(session).param("code", code.group(1)))
            .andExpect(redirectedUrl("/parents/inscription"));
    }

    @Test
    void enCasDeRefusLeCodeRestePriveMemeEnDemonstration() throws Exception {
        statut = 402;
        var session = new MockHttpSession();
        inscrire(session, "+21655123457");
        assertNotNull(envoi.get());
        mvc.perform(get("/inscription/verification").session(session))
            .andExpect(content().string(containsString("momentanément indisponible")))
            .andExpect(content().string(not(containsString("Le code est parti"))))
            .andExpect(content().string(not(containsString("code-demonstration"))))
            .andExpect(content().string(not(containsString("incident interne de test"))));
    }

    @Test
    void uneConfigurationPartielleOuUnPaysNonActiveNeDeclenchePasDeSms() {
        assertFalse(new SmsTransactionnel(json, new MockEnvironment(), adresse).configure());
        assertTrue(brevo("", "").configure());
        var sansExpediteur = brevo("cle-test", "");
        assertTrue(sansExpediteur.configure());
        assertThrows(IllegalStateException.class, () -> sansExpediteur.envoyer("22123456", "654321"));
        var tunisie = brevo("cle-test", "Nutq");
        assertThrows(IllegalStateException.class, () -> tunisie.envoyer("+33123456789", "654321"));
        assertNull(envoi.get());
    }

    @Test
    void lessaiInfobipEnvoieAuNumeroEtVerifieLeStatutApplicatif() {
        var transport = infobip("https://exemple.api.infobip.com");
        assertTrue(transport.configure());
        statut = 200;
        reponseInfobip.set("{\"messages\":[{\"messageId\":\"abc\",\"status\":{\"groupName\":\"PENDING\"}}]}");
        transport.envoyer("+21655123456", "654321");
        var message = envoi.get().path("messages").path(0);
        assertEquals("21655123456", message.path("destinations").path(0).path("to").asText());
        assertEquals("InfoSMS", message.path("sender").asText());
        assertTrue(message.path("content").path("text").asText().contains("654321"));

        reponseInfobip.set("{\"messages\":[{\"messageId\":\"abc\",\"status\":{\"groupName\":\"REJECTED\"}}]}");
        assertThrows(IllegalStateException.class, () -> transport.envoyer("+21655123456", "654321"));
        reponseInfobip.set("{\"messages\":[]}");
        assertThrows(IllegalStateException.class, () -> transport.envoyer("+21655123456", "654321"));
    }

    @Test
    void laCleInfobipResteSurSonDomaineHttps() {
        for (String base : new String[]{"http://exemple.api.infobip.com", "https://exemple.api.infobip.com.invalid",
                "https://personne@api.infobip.com", "https://api.infobip.com:8443", "https://api.infobip.com/path"}) {
            assertThrows(IllegalStateException.class, () -> infobip(base).envoyer("22123456", "654321"));
        }
        assertNull(envoi.get());
    }

    private void inscrire(MockHttpSession session, String numero) throws Exception {
        mvc.perform(post("/inscription").session(session).param("espace", "parent").param("nom", "Salma Test")
            .param("identifiant", numero).param("motDePasse", "nuage forêt cuivre tulipe"))
            .andExpect(redirectedUrl("/inscription/verification"));
    }
}
