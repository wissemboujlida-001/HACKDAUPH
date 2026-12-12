package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.model.Compte;
import tn.nutq.web.saisie.LecteurCompte;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.CompteService;

import java.util.Optional;

/** Connexion des parents et des orthophonistes, et création de leur compte. Le compte détermine l'espace ouvert. */
@Controller
public class ConnexionController {

    private final CompteService comptes;

    public ConnexionController(CompteService comptes) {
        this.comptes = comptes;
    }

    @GetMapping("/connexion")
    public String page(@RequestParam(name = "espace", defaultValue = "parent") String espace, Model model) {
        model.addAttribute("espace", "orthophoniste".equals(espace) ? "orthophoniste" : "parent");
        return "compte/connexion";
    }

    @PostMapping("/connexion")
    public String connecter(@RequestParam("identifiant") String identifiant,
                            @RequestParam("motDePasse") String motDePasse,
                            @RequestParam(name = "espace", defaultValue = "parent") String espace,
                            HttpServletRequest requete, RedirectAttributes messages) {
        Optional<Compte> compte = comptes.verifier(identifiant.strip(), motDePasse);
        if (compte.isEmpty()) {
            messages.addFlashAttribute("erreur", true);
            messages.addFlashAttribute("identifiant", identifiant);
            messages.addAttribute("espace", espace);
            return "redirect:/connexion";
        }
        HttpSession session = ouvrirSession(requete, compte.get());

        // Page demandée avant la connexion, si elle appartient à l'espace de ce compte
        String espaceDuCompte = compte.get().role().espace();
        boolean aDestination = session.getAttribute(AccesEspaces.DESTINATION) instanceof String page
            && page.startsWith(espaceDuCompte + "/");
        String destination = aDestination ? (String) session.getAttribute(AccesEspaces.DESTINATION) : espaceDuCompte;
        session.removeAttribute(AccesEspaces.DESTINATION);
        return "redirect:" + destination;
    }

    @GetMapping("/inscription")
    public String pageCreation(@RequestParam(name = "espace", defaultValue = "parent") String espace, Model model) {
        model.addAttribute("espace", "orthophoniste".equals(espace) ? "orthophoniste" : "parent");
        return "compte/creation";
    }

    /** Connecté tout de suite, le parent passe à l'inscription de son enfant, l'orthophoniste à son profil. */
    @PostMapping("/inscription")
    public String creerCompte(@RequestParam("nom") String nom,
                              @RequestParam("identifiant") String identifiant,
                              @RequestParam("motDePasse") String motDePasse,
                              @RequestParam(name = "espace", defaultValue = "parent") String espace,
                              HttpServletRequest requete, Model model) {
        boolean orthophoniste = "orthophoniste".equals(espace);
        try {
            LecteurCompte.verifier(nom, identifiant.strip(), motDePasse);
            Compte compte = orthophoniste
                ? comptes.creerOrthophoniste(nom.strip(), identifiant.strip(), motDePasse)
                : comptes.creerParent(nom.strip(), identifiant.strip(), motDePasse);
            ouvrirSession(requete, compte).removeAttribute(AccesEspaces.DESTINATION);
            return orthophoniste ? "redirect:/orthophoniste/profil" : "redirect:/parents/inscription";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie, sauf le mot de passe
            return pageCreation(espace, model);
        }
    }

    /** Change le numéro de session : un ancien numéro connu d'un tiers ne donne pas accès au compte. */
    private static HttpSession ouvrirSession(HttpServletRequest requete, Compte compte) {
        requete.getSession();
        requete.changeSessionId();
        HttpSession session = requete.getSession();
        session.setAttribute(AccesEspaces.COMPTE, compte);
        session.removeAttribute(AccesEspaces.INSCRIPTION); // commencée par un autre compte
        return session;
    }

    @PostMapping("/deconnexion")
    public String deconnecter(HttpSession session) {
        session.removeAttribute(AccesEspaces.COMPTE); // la séance de l'enfant continue
        return "redirect:/";
    }
}
