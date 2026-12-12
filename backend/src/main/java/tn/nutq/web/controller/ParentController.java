package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.model.Avancement;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.Reputation;
import tn.nutq.web.saisie.LecteurInscription;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.securite.AppareilEnfant;
import tn.nutq.web.service.AvisService;
import tn.nutq.web.service.PatientService;
import tn.nutq.web.service.ProgressionService;
import tn.nutq.web.service.SuiviService;

import java.util.List;

/** Espace parents : chaque parent ne voit que ses enfants. Le rôle est contrôlé par AccesEspaces. */
@Controller
public class ParentController {

    private final PatientService patients;
    private final SuiviService suivi;
    private final ProgressionService progressions;
    private final AvisService avis;
    private final AppareilEnfant appareil;

    public ParentController(PatientService patients, SuiviService suivi, ProgressionService progressions,
                            AvisService avis, AppareilEnfant appareil) {
        this.patients = patients;
        this.suivi = suivi;
        this.progressions = progressions;
        this.avis = avis;
        this.appareil = appareil;
    }

    /** Sans choix : l'enfant qui vient de jouer sur cet appareil, sinon le premier. */
    @GetMapping("/parents")
    public String avancement(@RequestParam(name = "enfant", required = false) String enfantId,
                             @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                             @SessionAttribute(name = AccesEspaces.JOUEUR, required = false) Patient joueur,
                             Model model) {
        List<Patient> enfants = patients.patientsDe(compte);
        model.addAttribute("enfants", enfants);
        model.addAttribute("compte", compte);
        if (enfants.isEmpty()) {
            return "parents/suivi";
        }
        Patient enfant = enfantId != null ? enfantDe(compte, enfantId)
            : enfants.stream().filter(e -> e.equals(joueur)).findFirst().orElse(enfants.get(0));
        model.addAttribute("enfant", enfant);
        model.addAttribute("avancement", Avancement.de(suivi.feedbacks(enfant.id())));
        model.addAttribute("progression", progressions.progression(enfant.id()));
        // Sa note et le lien pour donner un avis
        patients.orthophonistesDe(compte).stream().filter(o -> o.nom().equals(enfant.orthophoniste())).findFirst()
            .ifPresent(o -> model.addAttribute("reputation", new Reputation(o, avis.avis(o.id()))));
        model.addAttribute("infos", suivi.infosParents(enfant.id()));
        model.addAttribute("bilansParents", suivi.bilansParents(enfant.id()));
        return "parents/suivi";
    }

    /** Étape 1 : l'enfant. Il reste en session jusqu'au choix de l'orthophoniste, jamais dans l'adresse. */
    @GetMapping("/parents/inscription")
    public String formulaireInscription() {
        return "parents/inscription";
    }

    /** orthophoniste : déjà choisi si le parent vient de la page de ses avis. */
    @PostMapping("/parents/inscription")
    public String decrireEnfant(@RequestParam("prenom") String prenom,
                                @RequestParam("nom") String nom,
                                @RequestParam("naissance") String naissance,
                                @RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                                HttpSession session, Model model) {
        try {
            session.setAttribute(AccesEspaces.INSCRIPTION,
                LecteurInscription.lireEnfant(prenom, nom, naissance, orthophonisteId));
            return "redirect:/parents/inscription/orthophoniste";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie
            return formulaireInscription();
        }
    }

    /** Étape 2 : le classement des orthophonistes et leurs avis. */
    @GetMapping("/parents/inscription/orthophoniste")
    public String choixOrthophoniste(@SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                                     Model model) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        model.addAttribute("enfant", inscription);
        model.addAttribute("reputations", patients.orthophonistes().stream()
            .map(o -> new Reputation(o, avis.avis(o.id()))).sorted(Reputation.CLASSEMENT).toList());
        return "parents/choix";
    }

    @PostMapping("/parents/inscription/orthophoniste")
    public String inscrire(@RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                           @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                           @SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                           @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                           HttpSession session, Model model, RedirectAttributes messages) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        try {
            Patient enfant = patients.inscrire(compte,
                LecteurInscription.terminer(inscription, orthophonisteId, accord, patients.orthophonistes()));
            session.removeAttribute(AccesEspaces.INSCRIPTION);
            messages.addFlashAttribute("inscrit", true);
            messages.addAttribute("enfant", enfant.id());
            return "redirect:/parents";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage());
            return choixOrthophoniste(inscription, model);
        }
    }

    /** L'orthophoniste a déjà créé la fiche : le parent la rejoint avec le code reçu au cabinet. */
    @GetMapping("/parents/code")
    public String formulaireCode() {
        return "parents/code";
    }

    @PostMapping("/parents/code")
    public String rejoindre(@RequestParam("code") String code,
                            @RequestParam("naissance") String naissance,
                            @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                            @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                            Model model, RedirectAttributes messages) {
        try {
            LecteurInscription.verifierAccord(accord);
            Patient enfant = patients.rejoindre(compte, code, LecteurInscription.lireDate(naissance));
            messages.addFlashAttribute("inscrit", true);
            messages.addAttribute("enfant", enfant.id());
            return "redirect:/parents";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie
            return formulaireCode();
        }
    }

    /** Le parent ouvre l'espace enfant sans écrire l'identifiant. AccesEspaces le déconnecte en ouvrant la carte. */
    @PostMapping("/parents/jouer")
    public String faireJouer(@RequestParam("enfant") String enfantId,
                             @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                             HttpServletRequest requete, HttpServletResponse reponse) {
        appareil.commencer(enfantDe(compte, enfantId), requete, reponse);
        return "redirect:/enfant";
    }

    private Patient enfantDe(Compte compte, String enfantId) {
        return patients.trouver(compte, enfantId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
