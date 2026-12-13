package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Patient;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.PatientService;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "nutq.formule.prix=")
@AutoConfigureMockMvc
class AffichageSansTarifTest {
    @Autowired private MockMvc mvc;
    @Autowired private PatientService patients;

    @Test
    void lesFamillesVoientLaFormulePayanteEtPeuventLActiverAvecOuSansCode() throws Exception {
        Compte parent = new Compte("parent", "Parent", Compte.Role.PARENT);
        Compte ortho = new Compte("orthophoniste", "Dr. Amel Ben Ali", Compte.Role.ORTHOPHONISTE);
        LocalDate naissance = LocalDate.now().minusYears(7);
        Inscription inscription = new Inscription("Salma", "Test", naissance, "");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AccesEspaces.COMPTE, parent);
        session.setAttribute(AccesEspaces.INSCRIPTION, inscription);
        verifierMention(mvc.perform(get("/"))).andExpect(content().string(containsString("Formule gratuite")));
        verifierMention(mvc.perform(get("/parents/inscription/formule").session(session)));

        Patient enfant = patients.inscrire(parent, inscription);
        verifierMention(mvc.perform(get("/parents").param("enfant", enfant.id()).session(session)));
        verifierActivation(mvc.perform(get("/parents/enfants/" + enfant.id() + "/orthophoniste").session(session)));
        verifierActivation(mvc.perform(get("/parents/inscription/orthophoniste").session(session)));

        Patient invite = patients.ajouter(ortho, new Inscription("Nadia", "Test", naissance, "o1"));
        verifierActivation(mvc.perform(post("/parents/code").session(session)
            .param("code", patients.codeParent(invite.id()).orElseThrow()).param("naissance", naissance.toString())))
            .andExpect(content().string(containsString(invite.orthophoniste())));
    }

    @Test
    void aucunMontantAfficheDansUnHistoriqueVide() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AccesEspaces.COMPTE, new Compte("orthophoniste", "Dr. Amel Ben Ali", Compte.Role.ORTHOPHONISTE));
        verifierMention(mvc.perform(get("/orthophoniste/paiements").session(session)))
            .andExpect(content().string(containsString("85 %")))
            .andExpect(content().string(containsString("60 %")))
            .andExpect(content().string(containsString("Aucun paiement enregistré")));
    }

    private ResultActions verifierMention(ResultActions page) throws Exception {
        return page.andExpect(status().isOk())
            .andExpect(content().string(containsString("Formule payante")))
            .andExpect(content().string(containsString("après l’étude de marché")))
            .andExpect(content().string(not(containsString(" DT"))));
    }

    private ResultActions verifierActivation(ResultActions page) throws Exception {
        return verifierMention(page)
            .andExpect(content().string(matchesPattern("(?s).*<button (?![^>]*disabled)[^>]*>Activer Nutq Plus</button>.*")));
    }
}
