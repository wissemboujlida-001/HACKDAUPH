package tn.nutq.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Patient;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.PatientService;

import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"nutq.test.paiements=true", "nutq.formule.prix=30"})
@AutoConfigureMockMvc
class PaiementsTest {
    @Autowired private MockMvc mvc;
    @Autowired private PatientService patients;

    @Test
    void chaqueOrthophonisteConsulteSesPropresPaiements() throws Exception {
        Compte ortho = new Compte("orthophoniste", "Dr. Amel Ben Ali", Compte.Role.ORTHOPHONISTE);
        Compte autre = new Compte("orthophoniste2", "Dr. Karim", Compte.Role.ORTHOPHONISTE);
        Compte parent = new Compte("parent", "Parent", Compte.Role.PARENT);
        String page = "/orthophoniste/paiements";
        mvc.perform(get(page)).andExpect(redirectedUrl("/connexion?espace=orthophoniste"));
        mvc.perform(get(page).session(session(parent))).andExpect(redirectedUrl("/connexion?espace=orthophoniste"));
        mvc.perform(get(page).session(session(ortho))).andExpect(status().isOk())
            .andExpect(content().string(containsString("Aucun paiement enregistré")));

        LocalDate naissance = LocalDate.now().minusYears(8);
        Patient patient = patients.ajouter(ortho, new Inscription("Sana", "Cabinet", naissance, "o1"));
        patients.rejoindre(parent, patients.codeParent(patient.id()).orElseThrow(), naissance);
        patients.inscrire(parent, new Inscription("Nour", "Plateforme", naissance, "o1"));
        patients.inscrire(parent, new Inscription("Adam", "Confidentiel", naissance, "o2"));

        mvc.perform(get(page).session(session(ortho))).andExpect(status().isOk())
            .andExpect(content().string(containsString("Sana Cabinet")))
            .andExpect(content().string(containsString("Nour Plateforme")))
            .andExpect(content().string(not(containsString("Adam Confidentiel"))))
            .andExpect(content().string(containsString("85 %</td>")))
            .andExpect(content().string(containsString("60 %</td>")))
            .andExpect(content().string(containsString("Code du cabinet")))
            .andExpect(content().string(containsString("Choix sur Nutq")))
            .andExpect(model().attribute("totalGains", 43_500L))
            .andExpect(model().attribute("totalAbonnements", 60_000L))
            .andExpect(content().string(containsString("25,500 DT")))
            .andExpect(content().string(containsString("18,000 DT")));
        mvc.perform(get(page).session(session(autre))).andExpect(status().isOk())
            .andExpect(content().string(containsString("Adam Confidentiel")))
            .andExpect(content().string(not(containsString("Sana Cabinet"))))
            .andExpect(content().string(not(containsString("Nour Plateforme"))));
    }

    private static MockHttpSession session(Compte compte) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(AccesEspaces.COMPTE, compte);
        return session;
    }
}
