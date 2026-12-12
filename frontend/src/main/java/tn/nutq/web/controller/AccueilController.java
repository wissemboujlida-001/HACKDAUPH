package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import tn.nutq.web.securite.AppareilEnfant;

/** Accueil : choix de l'espace. L'enfant dont l'appareil se souvient peut continuer en un clic. */
@Controller
public class AccueilController {

    private final AppareilEnfant appareil;

    public AccueilController(AppareilEnfant appareil) {
        this.appareil = appareil;
    }

    @GetMapping("/")
    public String accueil(HttpServletRequest requete, Model model) {
        model.addAttribute("joueur", appareil.joueur(requete).orElse(null));
        return "accueil";
    }
}
