package tn.nutq.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.SessionAttribute;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.PaiementPlus;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.PatientService;

import java.util.List;

@Controller
public class PaiementsController {
    private final PatientService patients;

    public PaiementsController(PatientService patients) {
        this.patients = patients;
    }

    @GetMapping("/orthophoniste/paiements")
    public String paiements(@SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        List<PaiementPlus> paiements = patients.paiementsDe(compte);
        model.addAttribute("paiements", paiements);
        model.addAttribute("totalGains", paiements.stream().mapToLong(PaiementPlus::gainMillimes).sum());
        model.addAttribute("totalAbonnements", paiements.stream().mapToLong(PaiementPlus::montantMillimes).sum());
        return "orthophoniste/paiements";
    }
}
