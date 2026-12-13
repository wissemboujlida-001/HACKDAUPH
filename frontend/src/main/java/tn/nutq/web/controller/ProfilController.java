package tn.nutq.web.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.ProfilOrthophoniste;
import tn.nutq.web.saisie.LecteurProfil;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.PatientService;

import java.time.Year;
import java.util.List;

/** Profil que l'orthophoniste montre aux parents. Tant qu'il n'est pas rempli, les parents ne le voient pas. */
@Controller
@RequestMapping("/orthophoniste/profil")
public class ProfilController {

    private final PatientService patients;

    public ProfilController(PatientService patients) {
        this.patients = patients;
    }

    @GetMapping
    public String page(@SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Orthophoniste fiche = patients.orthophonistesDe(compte).stream().findFirst().orElse(null);
        return afficher(fiche, fiche == null ? List.of() : fiche.profil().specialites(),
            fiche == null ? List.of() : fiche.profil().langues(), model);
    }

    @PostMapping
    public String enregistrer(@RequestParam("ville") String ville,
                              @RequestParam(name = "debut", defaultValue = "0") int debut,
                              @RequestParam("diplome") String diplome,
                              @RequestParam(name = "specialites", defaultValue = "") List<String> specialites,
                              @RequestParam(name = "langues", defaultValue = "") List<String> langues,
                              @RequestParam("presentation") String presentation,
                              @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                              Model model, RedirectAttributes messages) {
        try {
            patients.enregistrerProfil(compte, LecteurProfil.lire(ville, debut, diplome, specialites, langues, presentation));
            messages.addFlashAttribute("enregistre", true);
            return "redirect:/orthophoniste/profil";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie
            return afficher(patients.orthophonistesDe(compte).stream().findFirst().orElse(null), specialites, langues, model);
        }
    }

    private static String afficher(Orthophoniste fiche, List<String> specialites, List<String> langues, Model model) {
        model.addAttribute("fiche", fiche);
        model.addAttribute("gouvernorats", ProfilOrthophoniste.GOUVERNORATS);
        model.addAttribute("specialitesChoisies", specialites);
        model.addAttribute("languesChoisies", langues);
        model.addAttribute("specialites", ProfilOrthophoniste.SPECIALITES);
        model.addAttribute("langues", ProfilOrthophoniste.LANGUES);
        model.addAttribute("annee", Year.now().getValue());
        return "orthophoniste/profil";
    }
}
