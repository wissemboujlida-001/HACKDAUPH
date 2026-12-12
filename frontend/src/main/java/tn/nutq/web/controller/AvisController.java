package tn.nutq.web.controller;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.Reputation;
import tn.nutq.web.saisie.LecteurAvis;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.AvisService;
import tn.nutq.web.service.PatientService;

/**
 * Avis sur les orthophonistes : les parents comparent et notent, l'orthophoniste lit et répond.
 * Seul le parent d'un enfant suivi peut noter. Le rôle est contrôlé par AccesEspaces.
 */
@Controller
public class AvisController {

    private final AvisService avis;
    private final PatientService patients;

    public AvisController(AvisService avis, PatientService patients) {
        this.avis = avis;
        this.patients = patients;
    }

    @GetMapping("/parents/orthophonistes")
    public String liste(@SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        model.addAttribute("reputations", patients.orthophonistes().stream()
            .map(this::reputation).sorted(Reputation.CLASSEMENT).toList());
        model.addAttribute("miens", patients.orthophonistesDe(compte));
        return "parents/orthophonistes";
    }

    @GetMapping("/parents/orthophonistes/{id}")
    public String page(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Orthophoniste orthophoniste = patients.orthophonistes().stream().filter(o -> o.id().equals(id)).findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("reputation", reputation(orthophoniste));
        model.addAttribute("peutNoter", suitUnEnfantDe(compte, id));
        model.addAttribute("sansOrthophoniste", patients.patientsDe(compte).stream().filter(p -> !p.isSuivi()).toList());
        model.addAttribute("monAvis", avis.avisDe(compte, id).orElse(null));
        return "parents/avis";
    }

    @PostMapping("/parents/orthophonistes/{id}/avis")
    public String noter(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                        @RequestParam(name = "note", defaultValue = "0") int note,
                        @RequestParam(name = "commentaire", defaultValue = "") String commentaire,
                        RedirectAttributes messages) {
        verifierSuivi(compte, id);
        try {
            avis.enregistrer(compte, id, LecteurAvis.lireNote(note), LecteurAvis.lireTexte(commentaire));
            messages.addFlashAttribute("message", "Merci ! Votre avis est publié.");
        } catch (IllegalArgumentException e) {
            messages.addFlashAttribute("erreur", e.getMessage());
            messages.addFlashAttribute("saisieNote", note);
            messages.addFlashAttribute("saisieCommentaire", commentaire);
        }
        return "redirect:/parents/orthophonistes/" + id + "#mon-avis";
    }

    @PostMapping("/parents/orthophonistes/{id}/avis/suppression")
    public String supprimer(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                            RedirectAttributes messages) {
        verifierSuivi(compte, id);
        avis.supprimer(compte, id);
        messages.addFlashAttribute("message", "Votre avis est supprimé.");
        return "redirect:/parents/orthophonistes/" + id + "#mon-avis";
    }

    @GetMapping("/orthophoniste/avis")
    public String avisRecus(@SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        if (patients.orthophonistesDe(compte).isEmpty()) {
            return "redirect:/orthophoniste/profil";
        }
        model.addAttribute("reputation", reputation(ficheDe(compte)));
        return "orthophoniste/avis";
    }

    @PostMapping("/orthophoniste/avis/{avis}")
    public String repondre(@PathVariable("avis") String avisId, @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                           @RequestParam("reponse") String reponse, RedirectAttributes messages) {
        try {
            avis.repondre(ficheDe(compte).id(), avisId, LecteurAvis.lireTexte(reponse));
            messages.addFlashAttribute("message", "Votre réponse est enregistrée.");
        } catch (IllegalArgumentException e) {
            messages.addFlashAttribute("erreur", e.getMessage());
        }
        return "redirect:/orthophoniste/avis";
    }

    private Reputation reputation(Orthophoniste orthophoniste) {
        return new Reputation(orthophoniste, avis.avis(orthophoniste.id()));
    }

    private Orthophoniste ficheDe(Compte orthophoniste) {
        return patients.orthophonistesDe(orthophoniste).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private boolean suitUnEnfantDe(Compte parent, String orthophonisteId) {
        return patients.orthophonistesDe(parent).stream().anyMatch(o -> o.id().equals(orthophonisteId));
    }

    private void verifierSuivi(Compte parent, String orthophonisteId) {
        if (!suitUnEnfantDe(parent, orthophonisteId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
