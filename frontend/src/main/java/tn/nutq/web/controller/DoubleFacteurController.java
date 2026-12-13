package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tn.nutq.web.compte.DoubleFacteur;
import tn.nutq.web.model.Compte;
import tn.nutq.web.securite.AccesEspaces;

@Controller
public class DoubleFacteurController {
    private static final String DEFI = "authentificationEnCours";
    private static final String VERIFICATION = "redirect:/connexion/verification";
    private final DoubleFacteur facteurs;
    private final boolean requis;

    public DoubleFacteurController(DoubleFacteur facteurs, @Value("${nutq.mfa.active:true}") boolean requis) {
        this.facteurs = facteurs;
        this.requis = requis;
    }

    String commencer(HttpServletRequest requete, Compte compte, String destination) {
        HttpSession session = nouvelleIdentite(requete);
        if (!requis) {
            session.setAttribute(AccesEspaces.COMPTE, compte);
            return "redirect:" + destination;
        }
        session.setAttribute(DEFI, facteurs.commencer(compte, destination));
        return VERIFICATION;
    }

    static HttpSession nouvelleIdentite(HttpServletRequest requete) {
        HttpSession session = requete.getSession();
        AccesEspaces.effacerIdentite(session);
        requete.changeSessionId();
        return session;
    }

    @GetMapping("/connexion/verification")
    public String page(HttpSession session, Model model, HttpServletResponse reponse) {
        reponse.setHeader("Cache-Control", "no-store");
        if (!(session.getAttribute(DEFI) instanceof DoubleFacteur.Defi defi) || defi.expireMaintenant()) {
            session.removeAttribute(DEFI);
            return "redirect:/connexion";
        }
        model.addAttribute("defi", defi);
        return "compte/double-facteur";
    }

    @PostMapping("/connexion/verification")
    public String verifier(@RequestParam(name = "code", defaultValue = "") String code, HttpServletRequest requete,
                           HttpServletResponse reponse, Model model) {
        reponse.setHeader("Cache-Control", "no-store");
        HttpSession session = requete.getSession();
        if (!(session.getAttribute(DEFI) instanceof DoubleFacteur.Defi defi) || defi.expireMaintenant()) {
            session.removeAttribute(DEFI);
            return "redirect:/connexion";
        }
        DoubleFacteur.Resultat resultat = facteurs.verifier(defi, code);
        if (resultat.remplacement() != null) {
            session.setAttribute(DEFI, resultat.remplacement());
            return VERIFICATION;
        }
        if (!resultat.confirme()) {
            model.addAttribute("erreur", resultat.erreur());
            return page(session, model, reponse);
        }
        nouvelleIdentite(requete).setAttribute(AccesEspaces.COMPTE, defi.compte());
        if (!resultat.secours().isEmpty()) {
            model.addAttribute("codes", resultat.secours());
            model.addAttribute("destination", defi.destination());
            return "compte/codes-secours";
        }
        return "redirect:" + defi.destination();
    }
}
